#!/usr/bin/env bash
# Builds and deploys one tree: its service with the Viewer (at /) and the Studio (at /studio/),
# as one worker.
#   scripts/deploy.sh <tree>
#
# <tree> is an environment in service/wrangler.toml: see service/wrangler.example.toml and
# README.md, "Deploying".
#
# Everything of a tree is in its [env.<tree>.vars]: WORKER_URL, its one address (the web apps call
# the service there, and the password pages link to its /studio/ unless STUDIO_URL is set), and
# VIEWER_PUBLIC (the Viewer without login). <tree>.cloud_service_url and <tree>.viewer_public in
# secret.properties are only for the desktop and mobile builds; when set, they must be the same.
#
# 1. builds the service (the same for every tree: its vars come from wrangler.toml) and both web
#    apps with the tree's WORKER_URL and VIEWER_PUBLIC (-Ptree, -Pdeploy: it stops on an address
#    that isn't https)
# 2. puts the web apps together in service/build/site, the [assets] of the tree's environment,
#    with the headers of service/site_headers
# 3. applies the new migrations to the tree's remote D1 database
# 4. puts the texts of the emails and password pages (service/texts/*.json) in the tree's R2
#    bucket, over what is there: service/texts is their source
# 5. deploys the tree's worker
#
# The site folder is the same for all trees, so it is built and deployed in one go: another
# tree's build in between would be deployed.
set -euo pipefail

tree="${1:?usage: $0 <tree>}"
root="$(cd "$(dirname "$0")/.." && pwd)"
config="$root/service/wrangler.toml"

grep -q "^\[env\.${tree}\]" "$config" 2>/dev/null \
    || { echo "No [env.${tree}] in service/wrangler.toml" >&2; exit 1; }

# The database name from the tree's [[env.<tree>.d1_databases]]
database=$(awk -v section="[[env.${tree}.d1_databases]]" '
    $0 == section { inside = 1; next }
    /^\[/ { inside = 0 }
    inside && $1 == "database_name" { gsub(/"/, "", $3); print $3; exit }
' "$config")
[[ -n "$database" ]] || { echo "No database_name for ${tree} in service/wrangler.toml" >&2; exit 1; }
# The bucket name from the tree's [[env.<tree>.r2_buckets]]
bucket=$(awk -v section="[[env.${tree}.r2_buckets]]" '
    $0 == section { inside = 1; next }
    /^\[/ { inside = 0 }
    inside && $1 == "bucket_name" { gsub(/"/, "", $3); print $3; exit }
' "$config")
[[ -n "$bucket" ]] || { echo "No bucket_name for ${tree} in service/wrangler.toml" >&2; exit 1; }

# A var of the tree's [env.<tree>.vars]
tree_var() {
    awk -v section="[env.${tree}.vars]" -v key="$1" '
        $0 == section { inside = 1; next }
        /^\[/ { inside = 0 }
        inside && $1 == key { sub(/^[^=]*=[ \t]*/, ""); sub(/[ \t]*#.*$/, ""); gsub(/"/, ""); print; exit }
    ' "$config"
}
# The tree's <name> in secret.properties (for the desktop and mobile builds), when set, must be
# [value], the var of wrangler.toml
same_in_secret_properties() {
    local name="$1" value="$2" var="$3" set_value
    set_value=$(sed -n -E "s/^[[:space:]]*${tree}\.${name}[[:space:]]*[=:][[:space:]]*([^[:space:]]*).*/\1/p" \
        "$root/secret.properties" 2>/dev/null | head -1 || true)
    if [[ -n "$set_value" && "${set_value%/}" != "$value" ]]; then
        echo "secret.properties: ${tree}.${name} differs from ${var} in service/wrangler.toml" >&2
        exit 1
    fi
}
worker_url="$(tree_var WORKER_URL)"
worker_url="${worker_url%/}"
[[ -n "$worker_url" ]] || { echo "No WORKER_URL in [env.${tree}.vars] of service/wrangler.toml" >&2; exit 1; }
viewer_public="$(tree_var VIEWER_PUBLIC)"
[[ "$viewer_public" == "true" ]] || viewer_public="false"
same_in_secret_properties cloud_service_url "$worker_url" WORKER_URL
same_in_secret_properties viewer_public "$viewer_public" VIEWER_PUBLIC

echo "== Building the service and the web apps of ${tree}"
cd "$root"
./gradlew :service:build \
    :app:viewer:webApp:wasmJsBrowserDistribution :app:studio:webApp:wasmJsBrowserDistribution \
    -Ptree="$tree" -Pdeploy -Pcloud_service_url="$worker_url" -Pviewer_public="$viewer_public"

echo "== The site: the Viewer at /, the Studio at /studio/"
site="$root/service/build/site"
rm -rf "$site"
mkdir -p "$site/studio"
cp -R "$root/app/viewer/webApp/build/dist/wasmJs/productionExecutable/." "$site/"
cp -R "$root/app/studio/webApp/build/dist/wasmJs/productionExecutable/." "$site/studio/"
cp "$root/service/site_headers" "$site/_headers"   # no frames, no referrer: see that file

cd "$root/service"
echo "== Migrations: ${database} (remote)"
npx wrangler d1 migrations apply "$database" --remote --env "$tree"

echo "== Texts: ${bucket}/texts/ (remote)"
for file in texts/*.json; do
    npx wrangler r2 object put "${bucket}/${file}" --file "$file" --content-type application/json --remote --env "$tree"
done

echo "== Deploying ${tree}"
npx wrangler deploy --env "$tree"
