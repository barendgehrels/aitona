#!/bin/sh
# Usage: data/sample/import_all.sh <administrator's email>: puts the documents and the texts of the
# emails in R2, then imports Bach and its images, logged in as that administrator (the password
# from AITONA_PASSWORD, else asked).
#
# A new database has no administrator yet. Then the script sends the invite to FIRST_ADMIN_EMAIL
# (wrangler.toml) and stops: locally the email, with its link, is in the log of wrangler dev.
# Choose a password there, and run the script again.
#
# Optional step before (and then start the service again, and migrate)
# rm -Rf service/.wrangler
#
# The import replaces all data: the service only allows that into an empty database, or with
# ALLOW_REPLACING_IMPORT = "true" in wrangler.toml.
#

# Locally by default. For a deployed tree (README.md, "Deploying"), override, for example:
#   AITONA_ADDRESS=https://<bach-address> AITONA_R2="--remote --env bach" \
#   AITONA_BUCKET=aitona-bach-media data/sample/import_all.sh <email>
address="${AITONA_ADDRESS:-http://localhost:8787}"
r2_flags="${AITONA_R2:---local}"
bucket="${AITONA_BUCKET:-aitona-media}"
email="${1:-}"

if [ -z "${email}" ]; then
  echo "Usage: $0 <administrator's email>" >&2
  exit 1
fi

# The documents, the texts of the emails and password pages (README.md, "Texts") and the information
# of the family (README.md, "Family information"): in R2, by default the local one of wrangler dev
# (from service/, as wrangler wants). No login needed: this is wrangler's own.
# r2_flags unquoted on purpose: it holds several words.
(cd service && npx wrangler r2 object put "${bucket}/documents/articles/bach-sample.pdf" --file ../data/sample/bach-sample.pdf ${r2_flags} \
  && for index_file in ../data/sample/index*.json; do
       npx wrangler r2 object put "${bucket}/documents/$(basename "${index_file}")" --file "${index_file}" ${r2_flags} || exit 1
     done \
  && for language_file in texts/*.json; do
       npx wrangler r2 object put "${bucket}/${language_file}" --file "${language_file}" ${r2_flags} || exit 1
     done \
  && for info_file in ../data/sample/tree-info*.md; do
       npx wrangler r2 object put "${bucket}/texts/$(basename "${info_file}")" --file "${info_file}" ${r2_flags} || exit 1
     done) || exit 1

# No administrator yet: the invite, and stop
if curl -s "${address}/first_admin" | grep -q '"isNeeded":true'; then
  curl -s -X POST -H "Content-Type: application/json" -d '{}' "${address}/first_admin/invite" > /dev/null
  echo "No administrator yet: the invite went to FIRST_ADMIN_EMAIL (locally: in the log of wrangler dev)."
  echo "Choose a password with its link, then run this script again."
  exit 0
fi

if [ -z "${AITONA_PASSWORD:-}" ]; then
  printf "Password of %s: " "${email}"
  stty -echo
  read -r AITONA_PASSWORD
  stty echo
  echo
fi
export AITONA_PASSWORD

# The JSON by python, so that any character of the password is fine
login_json=$(AITONA_EMAIL="${email}" python3 -c \
  'import json, os; print(json.dumps({"email": os.environ["AITONA_EMAIL"], "password": os.environ["AITONA_PASSWORD"]}))')
id_token=$(curl -s -X POST -H "Content-Type: application/json" -d "${login_json}" "${address}/login" \
  | python3 -c 'import json, sys; print(json.load(sys.stdin).get("idToken", ""))')
if [ -z "${id_token}" ]; then
  echo "Login failed (the password? Or are the accounts off: ACCOUNTS = \"false\" in wrangler.toml?)" >&2
  exit 1
fi

curl -X POST -H "Authorization: Bearer ${id_token}" \
  --data-binary @data/sample/bach.ged \
  "${address}/import?mark=sample"
echo

curl -s -o /dev/null -w "Portrait: %{http_code}\n" -X POST -H "Authorization: Bearer ${id_token}" -H "Content-Type: image/jpeg" \
  --data-binary @data/sample/0133723_johann-sebastian-bach.jpeg "${address}/person/media?individual=12&name=bach&title=Bach"
curl -s -o /dev/null -w "Portrait: %{http_code}\n" -X POST -H "Authorization: Bearer ${id_token}" -H "Content-Type: image/jpeg" \
  --data-binary @data/sample/js-bach-ddg-rembrandt-remake.jpg "${address}/person/media?individual=12&name=bach&title=Bach"
