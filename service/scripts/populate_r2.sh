#!/usr/bin/env bash
set -euo pipefail

usage()
{
    echo "Usage: $(basename $0) bucket {environment}"
    echo "       environment can be '--local' or '--remote --env bach', default is --local"
    bucket=$(cat wrangler.jsonc | jq '.r2_buckets[0].bucket_name')
    echo "       bucket name for local is: ${bucket}"
    exit
}

if [[ $# -lt 1 || "$1" == -* ]]; then
    usage
fi

bucket=$1
r2_flags="${2:---local}"

echo "=== Deploying to ${bucket} using ${r2_flags}"

for file in texts/*.html; do
  echo "  -> ${file} to ${bucket}"
  WRANGLER_LOG=error npx wrangler r2 object put "${bucket}/${file}" --file "${file}" --content-type text/html ${r2_flags} || exit 1
done
