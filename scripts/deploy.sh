#!/usr/bin/env bash
# Builds and deploys a family tree: its service with the Viewer (at /) and the Studio (at /studio/),
# all together as one worker.
#   scripts/deploy.sh <tree>
#
# <tree> is an environment in service/wrangler.jsonc: see service/README.md, "Deploying".
# Needs jq (brew install jq).
#
# Everything of a tree is in its env.<tree>.vars: WORKER_URL, its one address (the web apps call
# the service there, and the password pages link to its /studio/ unless STUDIO_URL is set), and
# VIEWER_PUBLIC (the Viewer without login), and SITE_NAME (the Viewer's title).
#
# 1. builds the service (the same for every tree: its vars come from wrangler.jsonc) and both web
#    apps with the tree's WORKER_URL, VIEWER_PUBLIC and SITE_NAME (-Ptree, -Pdeploy: it stops on an address
#    that isn't https)
# 2. puts the web apps together in service/build/site, the assets of the tree's environment,
#    with the headers of service/site_headers
# 3. applies the new migrations to the tree's remote D1 database
# 4. puts the templates of the emails and password pages (service/texts/*.html) in the tree's R2
#    bucket, over what is there: service/texts is their source
# 5. deploys the tree's worker including its secrets
#
# The site folder is the same for all trees, so it is built and deployed in one go: another
# tree's build in between would be deployed.
set -euo pipefail

tree="${1:?usage: $0 <tree>}"
root="$(cd "$(dirname "$0")/.." && pwd)"
wrangler_config="service/wrangler.jsonc"
config="$root/${wrangler_config}"

command -v jq >/dev/null || { echo "jq is needed: brew install jq" >&2; exit 1; }
[[ -f "$config" ]] || { echo "No ${wrangler_config}: copy service/wrangler.example.jsonc and fill it in" >&2; exit 1; }

# jsonc may have // and /* */ comments and trailing commas, which jq doesn't accept:
# remove them using Node's V8 JavaScript engine
json="$(node -e 'console.log(JSON.stringify(require("vm").runInNewContext("(" + require("fs").readFileSync(process.argv[1], "utf8") + ")"), null, 2))' "$config")"

jq -e --arg t "$tree" '.env[$t]' <<<"$json" >/dev/null \
    || { echo "No env.${tree} in ${wrangler_config}" >&2; exit 1; }

# The database name from the tree's d1_databases
database="$(jq -r --arg t "$tree" '.env[$t].d1_databases[0].database_name // empty' <<<"$json")"
[[ -n "$database" ]] || { echo "No database_name for ${tree} in ${wrangler_config}" >&2; exit 1; }

# The bucket name from the tree's r2_buckets
bucket="$(jq -r --arg t "$tree" '.env[$t].r2_buckets[0].bucket_name // empty' <<<"$json")"
[[ -n "$bucket" ]] || { echo "No bucket_name for ${tree} in ${wrangler_config}" >&2; exit 1; }

# Get the worker url
worker_url="$(jq -r --arg t "$tree" '.env[$t].vars["WORKER_URL"] // empty' <<<"$json")"
worker_url="${worker_url%/}"
[[ -n "$worker_url" ]] || { echo "No WORKER_URL in env.${tree}.vars in ${wrangler_config}" >&2; exit 1; }

# The site name (the apps' titles)
site_name="$(jq -r --arg t "$tree" '.env[$t].vars["SITE_NAME"] // empty' <<<"$json")"

# Get if the viewer is public (for showcases where login is not necessary)
viewer_public="$(jq -r --arg t "$tree" '.env[$t].vars["VIEWER_PUBLIC"] // empty' <<<"$json")"
[[ "$viewer_public" == "true" ]] || viewer_public="false"

# Get the route (for logging information)
route="$(jq -r --arg t "$tree" '.env[$t].routes[0].pattern // empty' <<<"$json")"

echo "== Building the service and the web apps for ${tree}"
cd "$root"
./gradlew :service:build \
    :app:viewer:webApp:wasmJsBrowserDistribution :app:studio:webApp:wasmJsBrowserDistribution \
    -Ptree="$tree" -Pdeploy -Pcloud_service_url="$worker_url" -Pviewer_public="$viewer_public" -Psite_name="$site_name"

echo "== Copy the web app (viewer and studio)"
site="$root/service/build/site"
rm -rf "$site"
mkdir -p "$site/studio"
cp -R "$root/app/viewer/webApp/build/dist/wasmJs/productionExecutable/." "$site/"
cp -R "$root/app/studio/webApp/build/dist/wasmJs/productionExecutable/." "$site/studio/"
cp "$root/service/site_headers" "$site/_headers"   # no frames, no referrer: see that file

cd "$root/service"


echo "== Migrations: ${database} (remote)"
WRANGLER_LOG=error npx wrangler d1 migrations apply "$database" --remote --env "$tree"

echo "== Templates: ${bucket}/texts/ (remote)"
for file in texts/*.html; do
    WRANGLER_LOG=error npx wrangler r2 object put "${bucket}/${file}" --file "$file" --content-type text/html --remote --env "$tree"
done

# The main step: deploy the app, including its secrets
echo "== Deploying ${tree} at ${worker_url} ${route}"
WRANGLER_LOG=error npx wrangler deploy --env "$tree" --secrets-file ".env.$tree"
