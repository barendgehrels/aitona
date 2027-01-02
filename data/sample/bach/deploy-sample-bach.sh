#!/usr/bin/env bash

# This script deploys media to the r2 bucket

set -euo pipefail

root="$(cd "$(dirname "$0")/../../.." && pwd)"
tree=bach

wrangler_config="service/wrangler.jsonc"
config="$root/${wrangler_config}"
json="$(node -e 'console.log(JSON.stringify(require("vm").runInNewContext("(" + require("fs").readFileSync(process.argv[1], "utf8") + ")"), null, 2))' "$config")"

bucket="$(jq -r --arg t "$tree" '.env[$t].r2_buckets[0].bucket_name // empty' <<<"$json")"
[[ -n "$bucket" ]] || { echo "No bucket_name for ${tree} in ${wrangler_config}" >&2; exit 1; }

cd ${root}/service

echo "== Deploying media to bucket ${bucket}"

# For the welcome/help text
WRANGLER_LOG=error npx wrangler r2 object put ${bucket}/texts/tree-info.md --env bach --file ../data/sample/bach/for-r2/tree-info.md --remote

# For the documents
WRANGLER_LOG=error npx wrangler r2 object put ${bucket}/documents/articles/bach-sample.pdf --file ../data/sample/bach/for-r2/bach-sample.pdf --remote
WRANGLER_LOG=error npx wrangler r2 object put ${bucket}/documents/articles/bach-origin.pdf --file ../data/sample/bach/for-r2/bach-origin.pdf --remote
WRANGLER_LOG=error npx wrangler r2 object put ${bucket}/documents/index.json --file ../data/sample/bach/for-r2/index.json --remote
WRANGLER_LOG=error npx wrangler r2 object put ${bucket}/documents/index-nl.json --file ../data/sample/bach/for-r2/index-nl.json --remote

