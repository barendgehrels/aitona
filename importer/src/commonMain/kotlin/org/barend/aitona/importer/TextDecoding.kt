package org.barend.aitona.importer

/**
 * Decodes the raw bytes of a GEDCOM file to text.
 *
 * The encoding comes from a byte order mark or from the `1 CHAR` header line:
 * UTF-8, UNICODE (UTF-16), ANSEL, or ANSI/ASCII/IBMPC (read as Windows-1252); another declared
 * charset is read as Windows-1252 too. Without either, valid UTF-8 is read as UTF-8, and
 * anything else as ANSEL: the GEDCOM 5.5 default, and what Genealogio (the Delphi version) wrote
 * without a `1 CHAR` line.
 *
 * The original importer always applied the ANSEL conversion, field by field.
 * Here the whole file is decoded up front, so UTF-8 files are not damaged.
 */
object TextDecoding {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return bytes.decodeToString(3, bytes.size)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return decodeUtf16(bytes, 2, littleEndian = true)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return decodeUtf16(bytes, 2, littleEndian = false)
        }
        return when (declaredCharset(bytes)) {
            "UTF-8", "UTF8", "UNICODE" -> bytes.decodeToString()
            "ANSEL" -> decodeAnsel(bytes)
            null -> if (isValidUtf8(bytes)) bytes.decodeToString() else decodeAnsel(bytes)
            else -> decodeWindows1252(bytes)
        }
    }

    /** The value of the `1 CHAR` line in the header, upper case, or null. */
    fun declaredCharset(bytes: ByteArray): String? {
        // The header is ASCII; look only at its start.
        val head = CharArray(minOf(bytes.size, 8192)) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()
        for (line in head.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("0 ") && !t.startsWith("0 HEAD")) break
            if (t.startsWith("1 CHAR ")) return t.substring(7).trim().uppercase()
        }
        return null
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean =
        try {
            // Decoding throws on an invalid sequence; the text itself is not needed
            bytes.decodeToString(throwOnInvalidSequence = true).let { true }
        } catch (e: CharacterCodingException) {
            false
        }

    private fun decodeUtf16(bytes: ByteArray, offset: Int, littleEndian: Boolean): String {
        val sb = StringBuilder((bytes.size - offset) / 2)
        var i = offset
        while (i + 1 < bytes.size) {
            val a = bytes[i].toInt() and 0xFF
            val b = bytes[i + 1].toInt() and 0xFF
            sb.append((if (littleEndian) (b shl 8) or a else (a shl 8) or b).toChar())
            i += 2
        }
        return sb.toString()
    }

    private val WINDOWS_1252_80_9F = charArrayOf(
        '€', '\u0081', '‚', 'ƒ', '„', '…', '†', '‡',
        'ˆ', '‰', 'Š', '‹', 'Œ', '\u008D', 'Ž', '\u008F',
        '\u0090', '‘', '’', '“', '”', '•', '–', '—',
        '˜', '™', 'š', '›', 'œ', '\u009D', 'ž', 'Ÿ',
    )

    fun decodeWindows1252(bytes: ByteArray): String {
        val chars = CharArray(bytes.size) {
            val b = bytes[it].toInt() and 0xFF
            if (b in 0x80..0x9F) WINDOWS_1252_80_9F[b - 0x80] else b.toChar()
        }
        return chars.concatToString()
    }

    // ANSEL (ANSI Z39.47) as used by GEDCOM. Spacing characters 0xA1..0xCF:
    private val ANSEL_SPACING: Map<Int, Char> = mapOf(
        0xA1 to 'Ł', 0xA2 to 'Ø', 0xA3 to 'Đ', 0xA4 to 'Þ', 0xA5 to 'Æ', 0xA6 to 'Œ',
        0xA7 to 'ʹ', 0xA8 to '·', 0xA9 to '♭', 0xAA to '®', 0xAB to '±', 0xAC to 'Ơ',
        0xAD to 'Ư', 0xAE to 'ʼ', 0xB0 to 'ʻ', 0xB1 to 'ł', 0xB2 to 'ø', 0xB3 to 'đ',
        0xB4 to 'þ', 0xB5 to 'æ', 0xB6 to 'œ', 0xB7 to 'ʺ', 0xB8 to 'ı', 0xB9 to '£',
        0xBA to 'ð', 0xBC to 'ơ', 0xBD to 'ư', 0xBE to '□', 0xBF to '■',
        0xC0 to '°', 0xC1 to 'ℓ', 0xC2 to '℗', 0xC3 to '©', 0xC4 to '♯', 0xC5 to '¿',
        0xC6 to '¡', 0xC7 to 'ß', 0xC8 to '€', 0xCD to 'e', 0xCE to 'o', 0xCF to 'ß',
    )

    // ANSEL combining diacritics (0xE0..0xFE) -> Unicode combining characters.
    // In ANSEL they come BEFORE the base character.
    private val ANSEL_COMBINING: Map<Int, Char> = mapOf(
        0xE0 to '̉', 0xE1 to '̀', 0xE2 to '́', 0xE3 to '̂',
        0xE4 to '̃', 0xE5 to '̄', 0xE6 to '̆', 0xE7 to '̇',
        0xE8 to '̈', 0xE9 to '̌', 0xEA to '̊', 0xEB to '︠',
        0xEC to '︡', 0xED to '̕', 0xEE to '̋', 0xEF to '̐',
        0xF0 to '̧', 0xF1 to '̨', 0xF2 to '̣', 0xF3 to '̤',
        0xF4 to '̥', 0xF5 to '̳', 0xF6 to '̲', 0xF7 to '̦',
        0xF8 to '̜', 0xF9 to '̮', 0xFA to '︢', 0xFB to '︣',
        0xFE to '̓',
    )

    // Precomposed characters for the common combinations: base letters and their composed form.
    private val COMPOSED: Map<Char, Pair<String, String>> = mapOf(
        '̀' to ("AEIOUaeiou" to "ÀÈÌÒÙàèìòù"),
        '́' to ("AEIOUYaeiouyCcNnSsZz" to "ÁÉÍÓÚÝáéíóúýĆćŃńŚśŹź"),
        '̂' to ("AEIOUaeiou" to "ÂÊÎÔÛâêîôû"),
        '̃' to ("ANOano" to "ÃÑÕãñõ"),
        '̄' to ("AEIOUaeiou" to "ĀĒĪŌŪāēīōū"),
        '̆' to ("AGUagu" to "ĂĞŬăğŭ"),
        '̇' to ("CEGIZcegz" to "ĊĖĠİŻċėġż"),
        '̈' to ("AEIOUaeiouy" to "ÄËÏÖÜäëïöüÿ"),
        '̌' to ("CDENRSTZcdenrstz" to "ČĎĚŇŘŠŤŽčďěňřšťž"),
        '̊' to ("AUau" to "ÅŮåů"),
        '̋' to ("OUou" to "ŐŰőű"),
        '̧' to ("CGKLNRSTcgklnrst" to "ÇĢĶĻŅŖŞŢçģķļņŗşţ"),
        '̨' to ("AEIUaeiu" to "ĄĘĮŲąęįų"),
    )

    fun decodeAnsel(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size)
        val pending = mutableListOf<Char>() // combining marks waiting for their base character
        for (byte in bytes) {
            val b = byte.toInt() and 0xFF
            val mark = ANSEL_COMBINING[b]
            if (mark != null) {
                pending.add(mark)
                continue
            }
            var base: Char = when {
                b < 0x80 -> b.toChar()
                else -> ANSEL_SPACING[b] ?: '?'
            }
            // Compose with the last mark when a precomposed form exists
            if (pending.size == 1) {
                val composed = COMPOSED[pending[0]]?.let { (bases, forms) ->
                    bases.indexOf(base).takeIf { it >= 0 }?.let { forms[it] }
                }
                if (composed != null) {
                    base = composed
                    pending.clear()
                }
            }
            sb.append(base)
            pending.forEach { sb.append(it) }
            pending.clear()
        }
        return sb.toString()
    }
}
