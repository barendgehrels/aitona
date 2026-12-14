package org.barend.aitona.documents

import kotlinx.serialization.Serializable

// The documents (newsletters, pictures of farms and graves, notes of meetings): files in R2 under
// documents/, in folders, with an index that the administrator maintains by hand
// (documents/index.json), uploaded with wrangler. A document in folder "graves/bach" is
// documents/graves/bach/<file>, and its path is "graves/bach/<file>". The titles and
// descriptions can be translated, as strings.xml: documents/index-nl.json has the same folders
// and files with Dutch titles; what it doesn't have stays as in index.json.
//   POST /documents          the index in the app's language: folders in their order, documents newest first
//   POST /documents/link     a short-lived URL of one document (by its path), to open in the browser
//   GET  /documents/<path>   the file, with such a link (or the token)

const val PATH_DOCUMENTS = "documents"
const val PATH_DOCUMENTS_LINK = "documents/link"

/** The R2 key of a document is this and its path; the index is the key below */
const val DOCUMENTS_PREFIX = "documents/"
const val DOCUMENTS_INDEX_KEY = "${DOCUMENTS_PREFIX}index.json"

/** A language as the apps and the index name it: "nl", "de" (ISO 639) */
fun isValidLanguage(language: String): Boolean = language.length in 2..3 && language.all { it in 'a'..'z' }

/** The key of the translated index of [language] (index-nl.json), or null for an invalid language */
fun documentsIndexKey(language: String): String? =
    if (isValidLanguage(language)) "${DOCUMENTS_PREFIX}index-$language.json" else null

/** The body of POST /documents: the app's language ("nl"); empty, or no body, for index.json as it is */
@Serializable
data class DocumentsRequest(val language: String = "")

/**
 * One document: [file] in R2 in its folder; [date] as YYYY-MM-DD, also for sorting; [language]
 * the language it is written in ("nl"), shown as a flag
 */
@Serializable
data class DocumentEntry(
    val file: String,
    val title: String,
    val date: String? = null,
    val description: String? = null,
    val language: String? = null,
)

/** A folder: [folder] is its name in R2 (and in the path), [title] what the app shows */
@Serializable
data class DocumentFolder(
    val folder: String,
    val title: String,
    val description: String? = null,
    val folders: List<DocumentFolder> = emptyList(),
    val documents: List<DocumentEntry> = emptyList(),
)

/** documents/index.json, and the answer of POST /documents: the top level */
@Serializable
data class DocumentsIndex(
    val folders: List<DocumentFolder> = emptyList(),
    val documents: List<DocumentEntry> = emptyList(),
)

/** [path]: the folders and the file, as "newsletters/2026-11.pdf" */
@Serializable
data class DocumentLinkRequest(val path: String)

@Serializable
data class DocumentLinkResponse(val url: String)

private const val MAX_NAME_LENGTH = 200

/** Folders within folders, at most this deep */
const val MAX_DOCUMENT_DEPTH = 5

/** A plain name of a file or folder: no separators, nothing hidden, not the index */
fun isValidDocumentName(name: String): Boolean =
    name.isNotBlank() && name.length <= MAX_NAME_LENGTH && !name.startsWith('.') &&
        '/' !in name && '\\' !in name && name != "index.json" && name.none { it.isISOControl() }

/** A path of folders and a file, each a plain name */
fun isValidDocumentPath(path: String): Boolean {
    val names = path.split('/')
    return names.size <= MAX_DOCUMENT_DEPTH + 1 && names.all { isValidDocumentName(it) }
}

/** The path of [document] in the folders [folders] (by their names) */
fun documentPath(folders: List<String>, document: DocumentEntry): String =
    (folders + document.file).joinToString("/")

private fun shownDocuments(documents: List<DocumentEntry>): List<DocumentEntry> =
    documents
        .filter { isValidDocumentName(it.file) && it.title.isNotBlank() }
        .sortedWith(compareByDescending<DocumentEntry> { it.date.orEmpty() })

private fun shownFolders(folders: List<DocumentFolder>, depth: Int): List<DocumentFolder> =
    if (depth > MAX_DOCUMENT_DEPTH) {
        emptyList()
    } else {
        folders
            .filter { isValidDocumentName(it.folder) && it.title.isNotBlank() }
            .distinctBy { it.folder }
            .map { it.copy(folders = shownFolders(it.folders, depth + 1), documents = shownDocuments(it.documents)) }
    }

/**
 * The usable part of the index: folders in the order of the index (a folder named twice: the
 * first), documents newest first and those without a date at the end, nothing that is not a
 * plain name or has no title, nothing deeper than MAX_DOCUMENT_DEPTH.
 */
fun shownIndex(index: DocumentsIndex): DocumentsIndex =
    DocumentsIndex(shownFolders(index.folders, 1), shownDocuments(index.documents))

private fun translatedDocuments(documents: List<DocumentEntry>, translations: List<DocumentEntry>): List<DocumentEntry> =
    documents.map { document ->
        val translation = translations.firstOrNull { it.file == document.file } ?: return@map document
        document.copy(
            title = translation.title.takeIf { it.isNotBlank() } ?: document.title,
            description = translation.description?.takeIf { it.isNotBlank() } ?: document.description,
        )
    }

private fun translatedFolders(folders: List<DocumentFolder>, translations: List<DocumentFolder>): List<DocumentFolder> =
    folders.map { folder ->
        val translation = translations.firstOrNull { it.folder == folder.folder } ?: return@map folder
        folder.copy(
            title = translation.title.takeIf { it.isNotBlank() } ?: folder.title,
            description = translation.description?.takeIf { it.isNotBlank() } ?: folder.description,
            folders = translatedFolders(folder.folders, translation.folders),
            documents = translatedDocuments(folder.documents, translation.documents),
        )
    }

/**
 * [index] with the titles and descriptions of [translation] (index-nl.json), by folder and file
 * name. What the translation doesn't have stays as it is; what only the translation has is left
 * out: the folders, files, dates and languages are those of [index].
 */
fun translatedIndex(index: DocumentsIndex, translation: DocumentsIndex): DocumentsIndex =
    DocumentsIndex(translatedFolders(index.folders, translation.folders), translatedDocuments(index.documents, translation.documents))

/** The paths of all documents of [index] (shown as shownIndex gives it) */
fun documentPaths(index: DocumentsIndex): Set<String> = buildSet {
    fun add(prefix: List<String>, folders: List<DocumentFolder>, documents: List<DocumentEntry>) {
        documents.forEach { add(documentPath(prefix, it)) }
        folders.forEach { add(prefix + it.folder, it.folders, it.documents) }
    }
    add(emptyList(), index.folders, index.documents)
}

/** The folder at [path] (folder names), or null when there is none */
fun DocumentsIndex.folderAt(path: List<String>): DocumentFolder? {
    var folders = this.folders
    var found: DocumentFolder? = null
    for (name in path) {
        found = folders.firstOrNull { it.folder == name } ?: return null
        folders = found.folders
    }
    return found
}

/** The Content-Type of a document, by its extension */
fun documentContentType(file: String): String = when (file.substringAfterLast('.', "").lowercase()) {
    "pdf" -> "application/pdf"
    "html", "htm" -> "text/html; charset=utf-8"
    "txt" -> "text/plain; charset=utf-8"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    else -> "application/octet-stream"
}
