package org.barend.aitona.documents

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.media.mediaLinkSignature
import org.barend.aitona.person.isValidSha256
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

@OptIn(DelicateCoroutinesApi::class)
class DocumentsTest {
    @Test
    fun aDocumentLinkIsNeverTheLinkOfAMediaOriginal() = GlobalScope.promise {
        val file = "a".repeat(64)              // a file named like a SHA-256
        assertFalse(isValidSha256(documentLinkSubject(file)))
        assertNotEquals(mediaLinkSignature("secret", file, 1L), mediaLinkSignature("secret", documentLinkSubject(file), 1L))
    }
}
