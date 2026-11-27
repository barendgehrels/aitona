package org.barend.aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals

class BatchesTest {
    @Test
    fun atMostMaxStatementsPerBatch() {
        val statements = (1..45).map { "S$it" }
        assertEquals(listOf(20, 20, 5), batches(statements, maxStatements = 20).map { it.size })
    }

    @Test
    fun atMostMaxBytesPerBatch() {
        val statements = List(5) { "x".repeat(400) }
        assertEquals(listOf(2, 2, 1), batches(statements, maxBytes = 1000).map { it.size })
    }

    @Test
    fun oneStatementLargerThanMaxBytesIsItsOwnBatch() {
        assertEquals(listOf(1, 1), batches(listOf("x".repeat(2000), "y"), maxBytes = 1000).map { it.size })
    }

    @Test
    fun noStatementsNoBatches() {
        assertEquals(emptyList(), batches(emptyList()))
    }
}
