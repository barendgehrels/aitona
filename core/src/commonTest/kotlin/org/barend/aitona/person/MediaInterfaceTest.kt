package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaInterfaceTest {
    @Test
    fun contentTypes() {
        assertEquals("image/jpeg", contentTypeOf("C:\\Photos\\Opa.JPG"))
        assertEquals("application/pdf", contentTypeOf("letters/1923.pdf"))
        assertEquals("image/png", contentTypeOf("scan", form = "PNG"))
        assertEquals("application/octet-stream", contentTypeOf("README"))
        assertTrue(canHaveDisplay("image/heic"))
        assertFalse(canHaveDisplay("image/tiff"))
    }

    @Test
    fun sha256s() {
        assertTrue(isValidSha256("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"))
        assertFalse(isValidSha256("BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"))
        assertFalse(isValidSha256("../../etc"))
    }

    @Test
    fun uploadedNames() {
        assertEquals("opa.jpg", safeMediaName("C:\\Photos\\opa.jpg"))
        assertEquals("a_b.png", safeMediaName("a:b.png"))
        assertEquals("file", safeMediaName(".."))
        assertEquals(120, safeMediaName("x".repeat(300) + ".jpeg").length)
        assertTrue(safeMediaName("x".repeat(300) + ".jpeg").endsWith(".jpeg"))
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals("aitona/ba7816bf8f01/opa.jpg", uploadedMediaPath(sha, "../opa.jpg"))
        assertEquals("jpg", mediaForm("Opa.JPG"))
        assertEquals(null, mediaForm("README"))
        assertEquals("opa 1920", proposedMediaTitle("opa_1920.jpg"))
    }
}
