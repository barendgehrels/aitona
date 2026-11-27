package org.barend.aitona.gedcom

/**
 * Groups SQL statements into D1 batches of at most [maxStatements] statements and about
 * [maxBytes] characters of SQL. Each statement is already below D1's 100 KB limit; this keeps
 * one batch request moderate in size.
 */
fun batches(statements: List<String>, maxStatements: Int = 20, maxBytes: Int = 2_000_000): List<List<String>> {
    require(maxStatements > 0)
    val result = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    var currentLength = 0
    for (statement in statements) {
        if (current.isNotEmpty() && (current.size >= maxStatements || currentLength + statement.length > maxBytes)) {
            result.add(current)
            current = mutableListOf()
            currentLength = 0
        }
        current.add(statement)
        currentLength += statement.length
    }
    if (current.isNotEmpty()) result.add(current)
    return result
}
