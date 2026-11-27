package org.barend.aitona.cloudflare

import kotlin.js.Promise

// Cloudflare D1, only what the service uses: https://developers.cloudflare.com/d1/worker-api/

external interface D1Database {
    fun prepare(query: String): D1PreparedStatement

    /** Runs the statements in one transaction: all of them, or none. */
    fun batch(statements: Array<D1PreparedStatement>): Promise<Array<D1Result>>
}

external interface D1PreparedStatement {
    /** Numbers, strings and null only: a Boolean goes in as 0 or 1, never a Long (a BigInt). */
    fun bind(vararg values: Any?): D1PreparedStatement

    /** The first row, or null. */
    fun <T> first(): Promise<T?>

    fun run(): Promise<D1Result>

    /** All rows. */
    fun <T> all(): Promise<D1Rows<T>>

    /** All rows, each as an array of its column values. */
    fun raw(): Promise<Array<Array<Any?>>>
}

external interface D1Rows<T> {
    val results: Array<T>
}

external interface D1Result {
    val success: Boolean
    val meta: D1Meta
}

external interface D1Meta {
    /** The rows the statement changed: 0 when a guarded UPDATE or DELETE found nothing. */
    val changes: Int
}
