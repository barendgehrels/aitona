# Usage: data/sample/import_all.sh [email]: imports Bach and its images; with an email address,
# also invites that address as the first administrator.
#
# Optional step before (and then start the service again, and migrate)
# rm -Rf service/.wrangler
#

# For local usage
token="$(sed -n 's/^IMPORT_TOKEN=//p' service/.env | tail -n1)"
address="http://localhost:8787"

email="${1:-}"

curl -X POST -H "Authorization: Bearer ${token}" \
  --data-binary @data/sample/bach.ged \
  "${address}/import?mark=sample"

curl -X POST -H "Authorization: Bearer ${token}" -H "Content-Type: image/jpeg" \
  --data-binary @data/sample/0133723_johann-sebastian-bach.jpeg "${address}/person/media?individual=12&name=bach&title=Bach"
curl -X POST -H "Authorization: Bearer ${token}" -H "Content-Type: image/jpeg" \
  --data-binary @data/sample/js-bach-ddg-rembrandt-remake.jpg "${address}/person/media?individual=12&name=bach&title=Bach"

# The documents: in the local R2 of wrangler dev (from service/, as wrangler wants)
(cd service && npx wrangler r2 object put aitona-media/documents/music/bach-bwv-846.pdf --file ../data/sample/bach-bwv-846.pdf --local \
  && npx wrangler r2 object put aitona-media/documents/index.json --file ../data/sample/index.json --local)

if [ -n "${email}" ]; then
  curl -X POST -H "Authorization: Bearer ${token}" -H "Content-Type: application/json" \
    -d "{\"email\":\"${email}\",\"name\":\"sample\",\"isAdmin\":true}" "${address}/users/invite"
fi
