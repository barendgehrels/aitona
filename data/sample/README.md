# Sample GEDCOM files

| File | What | Source |
|---|---|---|
| `555SAMPLE.GED` | the sample of the GEDCOM 5.5.5 specification: 3 individuals, 2 families | [gedcom.org](https://www.gedcom.org) |
| `bach.ged` | the Bach family: 33 individuals, 14 families, 55 events | [D-Jeffrey/gedcom-samples](https://github.com/D-Jeffrey/gedcom-samples/blob/main/bach.ged) |
| `0133723_johann-sebastian-bach.jpeg` | a portrait of Johann Sebastian Bach, public domain: a media object (OBJE) of `bach.ged`, to try uploading media | [myhero.com](https://myhero.com/johann-sebastian-bach) |
| `js-bach-ddg-rembrandt-remake.jpg` | the same portrait in color, a personal remake: the second media object | own work |
| `bach-sample.pdf` | "A Family of Musicians", a text about the Bach family: the document of the Documents page | own work |
| `index.json` | the index of the documents, uploaded to R2 as `documents/index.json` | own work |
| `index-nl.json` | its Dutch titles, uploaded as `documents/index-nl.json` | own work |
| `tree-info.md` | the information of the family (the Info page), uploaded as `texts/tree-info.md` | own work |
| `tree-info-nl.md` | its Dutch version, uploaded as `texts/tree-info-nl.md` | own work |

The GEDCOM files are used by the tests in `cli`. `bach.ged` is changed: Johann Sebastian Bach
(@I12@) has both portraits and a note about each.
