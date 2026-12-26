# Deprecated

# # The documents, the templates of the emails and password pages (README.md, "Texts and templates") and the information
# # of the family (README.md, "Family information"): in R2, by default the local one of wrangler dev
# # (from service/, as wrangler wants). No login needed: this is wrangler's own.
# # r2_flags unquoted on purpose: it holds several words.
# (cd service && npx wrangler r2 object put "${bucket}/documents/articles/bach-sample.pdf" --file ../data/sample/bach-sample.pdf ${r2_flags} \
#   && for index_file in ../data/sample/index*.json; do
#        npx wrangler r2 object put "${bucket}/documents/$(basename "${index_file}")" --file "${index_file}" ${r2_flags} || exit 1
#      done \

#   && for info_file in ../data/sample/tree-info*.md; do
#        npx wrangler r2 object put "${bucket}/texts/$(basename "${info_file}")" --file "${info_file}" ${r2_flags} || exit 1
#      done) || exit 1


# curl -s -o /dev/null -w "Portrait: %{http_code}\n" -X POST -H "Authorization: Bearer ${id_token}" -H "Content-Type: image/jpeg" \
#   --data-binary @data/sample/0133723_johann-sebastian-bach.jpeg "${address}/person/media?individual=12&name=bach&title=Bach"
# curl -s -o /dev/null -w "Portrait: %{http_code}\n" -X POST -H "Authorization: Bearer ${id_token}" -H "Content-Type: image/jpeg" \
#   --data-binary @data/sample/js-bach-ddg-rembrandt-remake.jpg "${address}/person/media?individual=12&name=bach&title=Bach"
