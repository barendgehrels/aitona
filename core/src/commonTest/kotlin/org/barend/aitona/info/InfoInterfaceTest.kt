package org.barend.aitona.info

import kotlin.test.Test
import kotlin.test.assertEquals

class InfoInterfaceTest {
    @Test
    fun theFileOfALanguageIsNextToTheEnglishOne() {
        assertEquals("texts/tree-info-nl.md", treeInfoKey("nl"))
        assertEquals("texts/tree-info-de.md", treeInfoKey(" DE "))
    }

    @Test
    fun englishAndAnythingElseIsTheEnglishFile() {
        assertEquals(TREE_INFO_KEY, treeInfoKey(""))
        assertEquals(TREE_INFO_KEY, treeInfoKey("en"))
        assertEquals(TREE_INFO_KEY, treeInfoKey("nl-BE"))
        assertEquals(TREE_INFO_KEY, treeInfoKey("../secret"))
        assertEquals(TREE_INFO_KEY, treeInfoKey("n1"))
    }
}
