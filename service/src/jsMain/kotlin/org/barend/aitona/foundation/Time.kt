package org.barend.aitona.foundation

import kotlin.js.Date

fun nowMillis(): Double = Date.now()

fun nowSeconds(): Long = (nowMillis() / 1000).toLong()

/** ISO 8601 in UTC, as the database stores times: they sort and compare as strings. */
fun nowIso(): String = isoAt(nowMillis())

fun isoAt(millis: Double): String = Date(millis).toISOString()

/** The ISO time [seconds] from now (negative: ago). */
fun isoIn(seconds: Long): String = isoAt(nowMillis() + seconds * 1000.0)
