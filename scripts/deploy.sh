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
# VIEWER_PUBLIC (the Viewer without login).
#
# First it checks the tree's secrets (npx wrangler secret list): MEDIA_LINK_SECRET and TOKEN_SECRET
# must be set, or it stops; RESEND_API_KEY is optional, without it it only warns.
#
# 1. builds the service (the same for every tree: its vars come from wrangler.jsonc) and both web
#    apps with the tree's WORKER_URL and VIEWER_PUBLIC (-Ptree, -Pdeploy: it stops on an address
#    that isn't https)
# 2. puts the web apps together in service/build/site, the assets of the tree's environment,
#    with the headers of service/site_headers
# 3. applies the new migrations to the tree's remote D1 database
# 4. puts the templates of the emails and password pages (service/texts/*.html) in the tree's R2
#    bucket, over what is there: service/texts is their source
# 5. deploys the tree's worker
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

# wrangler.jsonc may have // and /* */ comments and trailing commas, which jq doesn't read: remove
# them (outside strings) and print plain JSON
strip_jsonc() {
    awk '
    { text = text $0 "\n" }
    END {
        n = length(text); out = ""; instr = 0; i = 1
        while (i <= n) {
            c = substr(text, i, 1)
            if (instr) {
                out = out c
                if (c == "\\") { out = out substr(text, i + 1, 1); i += 2; continue }
                if (c == "\"") instr = 0
                i++; continue
            }
            if (c == "\"") { instr = 1; out = out c; i++; continue }
            if (substr(text, i, 2) == "//") { while (i <= n && substr(text, i, 1) != "\n") i++; continue }
            if (substr(text, i, 2) == "/*") { i += 2; while (i <= n && substr(text, i, 2) != "*/") i++; i += 2; continue }
            out = out c; i++
        }
        gsub(/,[ \t\r\n]*}/, "}", out)
        gsub(/,[ \t\r\n]*]/, "]", out)
        printf "%s", out
    }' "$1"
}
json="$(strip_jsonc "$config")"

jq -e --arg t "$tree" '.env[$t]' <<<"$json" >/dev/null \
    || { echo "No env.${tree} in ${wrangler_config}" >&2; exit 1; }

# The database name from the tree's d1_databases
database="$(jq -r --arg t "$tree" '.env[$t].d1_databases[0].database_name // empty' <<<"$json")"
[[ -n "$database" ]] || { echo "No database_name for ${tree} in ${wrangler_config}" >&2; exit 1; }

# The bucket name from the tree's r2_buckets
bucket="$(jq -r --arg t "$tree" '.env[$t].r2_buckets[0].bucket_name // empty' <<<"$json")"
[[ -n "$bucket" ]] || { echo "No bucket_name for ${tree} in ${wrangler_config}" >&2; exit 1; }

# A var of the tree's env.<tree>.vars
tree_var() {
    jq -r --arg t "$tree" --arg k "$1" '.env[$t].vars[$k] // empty' <<<"$json"
}
worker_url="$(tree_var WORKER_URL)"
worker_url="${worker_url%/}"
[[ -n "$worker_url" ]] || { echo "No WORKER_URL in env.${tree}.vars of service/wrangler.jsonc" >&2; exit 1; }
viewer_public="$(tree_var VIEWER_PUBLIC)"
[[ "$viewer_public" == "true" ]] || viewer_public="false"

# The secrets of the tree's worker, from wrangler secret list (as JSON: [{"name": ..., "type": ...}])
check_secrets() {
    local listed names missing=() name
    if ! listed="$(cd "$root/service" && npx wrangler secret list --env "$tree")"; then
        echo "Could not list the secrets of ${tree}: npx wrangler secret list --env ${tree} failed" >&2
        exit 1
    fi
    names="$(jq -r '.[].name' <<<"$listed")" || { echo "Unexpected output of wrangler secret list --env ${tree}" >&2; exit 1; }

    for name in MEDIA_LINK_SECRET TOKEN_SECRET RESEND_API_KEY; do
        grep -qx "$name" <<<"$names" || missing+=("$name")
    done
    if (( ${#missing[@]} > 0 )); then
        for name in "${missing[@]}"; do
            echo "Missing secret ${name} in ${tree}: npx wrangler secret put ${name} --env ${tree}" >&2
        done
        exit 1
    fi
}

echo "== Checking the secrets of ${tree}"
check_secrets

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
WRANGLER_LOG=error npx wrangler d1 migrations apply "$database" --remote --env "$tree"

echo "== Templates: ${bucket}/texts/ (remote)"
for file in texts/*.html; do
    WRANGLER_LOG=error npx wrangler r2 object put "${bucket}/${file}" --file "$file" --content-type text/html --remote --env "$tree"
done

echo "== Deploying ${tree}"
WRANGLER_LOG=error npx wrangler deploy --env "$tree"
