package org.barend.aitona.charts

import org.barend.aitona.person.displayName
import org.barend.aitona.tree.Genealogy
import org.barend.aitona.tree.TreeIndividual
import org.barend.aitona.tree.sortDateYear
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// A descendant fan: the selected individual in the middle, a generation per ring, the youngest
// on the outside. In millimeters, as printed; the screen scales it. What does not fit is left out.

/** One point (typographic) in millimeters */
const val PT = 0.3528f

/** The radius of the middle disc */
const val CENTER_R = 17f

/** The ring widths from the middle outwards: 4 generations around the middle; the last is the widest */
val RINGS = listOf(19f, 16f, 17.5f, 20.5f)

/** The radius of the whole fan */
val FAN_RADIUS = CENTER_R + RINGS.sum()

/** The generations shown: the middle and the rings */
val FAN_GENERATIONS = RINGS.size + 1

/** Partners are shown in the middle and in the first ring, nowhere else */
private const val PARTNER_DEPTH = 1

/** The line height, relative to the font size */
private const val LINE_HEIGHT = 1.18f

/** The dates and the partners are a little smaller than the name */
private const val SMALLER = 0.88f

enum class FanStyle(val isBold: Boolean) { Name(true), Dates(false), Partner(false) }

data class FanLine(val text: String, val style: FanStyle)

/** A line as it is drawn: [size] in points */
data class SizedLine(val text: String, val style: FanStyle, val size: Float)

/** The width of a text in ems (relative to its font size), as the screen measures it */
fun interface TextWidth {
    fun em(text: String, isBold: Boolean): Float
}

/** The width in millimeters of [text] at [size] points */
private fun TextWidth.mm(text: String, style: FanStyle, size: Float) = em(text, style.isBold) * size * PT

private fun styleSize(style: FanStyle, size: Float) = if (style == FanStyle.Name) size else size * SMALLER

/** A partner: the name as known, and shorter (the first given name with the surname) when it has more than two words */
data class FanPartner(val name: String, val short: String, val dates: String)

/** One individual of the fan, with their descendants up to the outer ring */
class FanPerson(
    val id: Int,
    val depth: Int,
    /** The name, then shorter forms */
    val names: List<String>,
    /** "1685–1750", "* 1950", "† 1720", "†" or empty */
    val dates: String,
    val partners: List<FanPartner>,
    val children: List<FanPerson>,
    /** In the outer ring: the number of children not shown */
    val more: Int,
) {
    /** The share of the circle */
    var leaves: Float = 1f
        internal set
    /** Angles in degrees, clockwise from the top */
    var a0: Float = 0f
        internal set
    var a1: Float = 0f
        internal set
}

/** A segment as it is drawn: [r0] to [r1] (mm) from [a0] to [a1] (degrees, clockwise from the top) */
data class FanSegment(
    val id: Int,
    val depth: Int,
    val r0: Float,
    val r1: Float,
    val a0: Float,
    val a1: Float,
    val accent: Long,
    val fill: Long,
    /** Empty when nothing fits */
    val lines: List<SizedLine>,
    /** The radius of the middle of the text */
    val textRadius: Float,
    /** The children not shown, as +N just outside the fan */
    val more: Int,
)

data class FanChartLayout(
    val rootId: Int,
    val center: List<SizedLine>,
    val centerAccent: Long,
    val segments: List<FanSegment>,
)

// Colors as 0xAARRGGBB
const val INK = 0xFF1F2933
const val MUTED = 0xFF5F6B76
private const val WHITE = 0xFFFFFFFF

/** The accents: teal, terracotta, purple; slate for the middle */
private val ACCENTS = listOf(0xFF1B7F79, 0xFFC8553D, 0xFF6B4FA1)
private const val SLATE = 0xFF4A6582

/** The fan of [rootId]'s descendants; null when [rootId] is not in the tree */
fun fanLayout(genealogy: Genealogy, rootId: Int, width: TextWidth): FanChartLayout? {
    val root = fanPerson(genealogy, rootId, 0) ?: return null
    widen(root, root.leaves, width)
    relevel(root)
    assign(root, 0f, 360f)
    val segments = mutableListOf<FanSegment>()
    val colors = childColors(root.children.size)
    for ((child, color) in root.children.zip(colors)) addSegments(child, color, segments, width)
    return FanChartLayout(rootId, centerLines(root, width), SLATE, segments)
}

/** The years of a life, short: "1685–1750", "* 1950", "† 1720", "†" when only the death is known, or empty */
fun lifeYears(individual: TreeIndividual): String {
    val born = sortDateYear(individual.birth?.sortDate)
    val died = sortDateYear(individual.death?.sortDate)
    return when {
        born != null && died != null -> "$born–$died"
        born != null -> "* $born"
        died != null -> "† $died"
        individual.death != null -> "†"
        else -> ""
    }
}

/**
 * The name, then shorter forms: the first given name with the surname, then the first given name.
 * Words joined by an underscore stay together ("Mary_Ann"); the forms show a space.
 */
fun shortNames(raw: String, surname: String? = null): List<String> {
    val words = raw.split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return listOf("?")
    val out = mutableListOf(displayName(words.joinToString(" ")))
    if (words.size > 2) {
        val start = surnameStart(words, surname)
        out += displayName((listOf(words[0]) + words.drop(start)).joinToString(" "))
    }
    if (words.size > 1) out += displayName(words[0])
    return out.distinct()
}

/** Where the surname starts: the surname given, else the first word after the first in lower case (van, de, …), else the last word */
internal fun surnameStart(words: List<String>, surname: String?): Int {
    val known = surname?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
    if (known.isNotEmpty() && known.size < words.size && words.takeLast(known.size) == known) {
        // With its prefixes in lower case before it ("van Beethoven")
        var start = words.size - known.size
        while (start > 1 && words[start - 1].firstOrNull()?.isLowerCase() == true) start--
        return start
    }
    return (1 until words.size).firstOrNull { words[it].firstOrNull()?.isLowerCase() == true } ?: words.lastIndex
}

private fun fanPerson(genealogy: Genealogy, id: Int, depth: Int): FanPerson? {
    val individual = genealogy[id] ?: return null
    val partners = genealogy.partners(id).mapNotNull { genealogy[it] }.map { partner ->
        val forms = shortNames(partner.name.orEmpty(), partner.surname)
        val words = partner.name.orEmpty().split(' ').count { it.isNotBlank() }
        FanPartner(forms[0], if (words > 2) forms[1] else forms[0], lifeYears(partner))
    }
    val kids = genealogy.children(id).map { it.id }
    val isOuter = depth == RINGS.size
    val children = if (isOuter) emptyList() else kids.mapNotNull { fanPerson(genealogy, it, depth + 1) }
    return FanPerson(
        id, depth, shortNames(individual.name.orEmpty(), individual.surname), lifeYears(individual),
        partners, children, more = if (isOuter) kids.size else 0,
    ).apply { leaves = baseLeaves(this) }
}

/**
 * One share per person on the outside; a little more for an inner person with a single line of
 * descendants, else their segment is too narrow for a name.
 */
private fun baseLeaves(p: FanPerson): Float =
    max(p.children.sumOf { it.leaves.toDouble() }.toFloat(), if (p.children.isNotEmpty() && p.depth <= 2) 1.8f else 1f)

private fun innerRadius(depth: Int) = CENTER_R + RINGS.take(depth - 1).sum()

/** The contents from rich to poor; with partners (the first ring) every variant with partners comes first */
internal fun candidates(p: FanPerson, withPartners: Boolean): List<List<FanLine>> {
    val out = mutableListOf<List<FanLine>>()
    if (withPartners && p.partners.isNotEmpty()) {
        for (isShort in listOf(false, true)) {
            val partners = p.partners.map { FanLine("⚭ " + if (isShort) it.short else it.name, FanStyle.Partner) }
            for (name in p.names) out += listOf(FanLine(name, FanStyle.Name), FanLine(p.dates, FanStyle.Dates)) + partners
            for (name in p.names) out += listOf(FanLine(name, FanStyle.Name)) + partners
        }
    }
    if (p.dates.isNotEmpty()) for (name in p.names) out += listOf(FanLine(name, FanStyle.Name), FanLine(p.dates, FanStyle.Dates))
    for (name in p.names) out += listOf(FanLine(name, FanStyle.Name))
    return out.map { lines -> lines.filter { it.text.isNotEmpty() } }.distinct()
}

/**
 * A person without children close to the middle (often a child who died young) gets a wider
 * segment, so their name fits in their own ring.
 */
private fun widen(p: FanPerson, total: Float, width: TextWidth) {
    for (c in p.children) widen(c, total, width)
    if (p.children.isNotEmpty() || p.more > 0 || p.depth == 0 || p.depth > RINGS.size - 2) return
    val r0 = innerRadius(p.depth)
    val r1 = r0 + RINGS[p.depth - 1]
    val size = if (p.depth > PARTNER_DEPTH) 5.4f else 4.8f
    val lh = size * PT * LINE_HEIGHT
    for (lines in candidates(p, p.depth <= PARTNER_DEPTH)) {
        val length = lines.maxOf { width.mm(it.text, it.style, styleSize(it.style, size)) }
        if (length <= r1 - r0 - 2.2f) {
            val angle = degrees((lh * lines.size + 0.9f) / (r1 - 1f - length))
            p.leaves = max(p.leaves, min(3.5f, angle / 360f * total))
            return
        }
    }
}

/** The shares again from the outside in, after widen */
private fun relevel(p: FanPerson): Float {
    if (p.children.isNotEmpty()) {
        p.leaves = max(p.children.sumOf { relevel(it).toDouble() }.toFloat(), if (p.depth <= 2) 1.8f else 1f)
    }
    return p.leaves
}

/** The angles, proportional to the shares */
private fun assign(p: FanPerson, a0: Float, a1: Float) {
    p.a0 = a0
    p.a1 = a1
    var a = a0
    val total = p.children.sumOf { it.leaves.toDouble() }.toFloat()
    for (c in p.children) {
        val span = (a1 - a0) * c.leaves / total
        assign(c, a, a + span)
        a += span
    }
}

private fun degrees(radians: Float) = radians * 180f / PI.toFloat()

private fun radians(degrees: Float) = degrees * PI.toFloat() / 180f

private data class Fit(val lines: List<SizedLine>, val radius: Float)

/**
 * Radial text: the richest content that fits between [rIn] and [rOut], where the wedge of [span]
 * degrees is wide enough for its lines. With partners first at every size, so a larger size
 * without partners does not win.
 */
private fun fitRadial(p: FanPerson, span: Float, rIn: Float, rOut: Float, sizes: List<Float>, center: Boolean, width: TextWidth): Fit? {
    val every = candidates(p, p.depth <= PARTNER_DEPTH)
    val groups = every.partition { lines -> lines.any { it.style == FanStyle.Partner } }.toList()
    for (group in groups) {
        for (size in sizes) {
            val lh = size * PT * LINE_HEIGHT
            for (lines in group) {
                val sized = lines.map { SizedLine(it.text, it.style, styleSize(it.style, size)) }
                val length = sized.maxOf { width.mm(it.text, it.style, it.size) }
                var start = max(rIn + 1f, (lh * lines.size + 0.7f) / radians(span))
                if (start + length <= rOut - 1f) {
                    if (center) start = max(start, (rIn + rOut) / 2 - length / 2)
                    return Fit(sized, start + length / 2)
                }
            }
        }
    }
    return null
}

private val SIZES = listOf(6f, 5.4f, 4.8f)
private val PARTNER_SIZES = SIZES + 4.4f

private fun addSegments(p: FanPerson, accent: Long, out: MutableList<FanSegment>, width: TextWidth) {
    val r0 = innerRadius(p.depth)
    val r1 = r0 + RINGS[p.depth - 1]
    val span = p.a1 - p.a0
    // Without descendants, and no room in its own ring: the segment goes on, one ring further
    val isExtended = p.children.isEmpty() && p.more == 0 && p.depth in 2 until RINGS.size &&
        fitRadial(p, span, r0, r1, SIZES, center = true, width) == null
    val outer = if (isExtended) r1 + RINGS[p.depth] else r1
    val sizes = if (p.depth <= PARTNER_DEPTH) PARTNER_SIZES else SIZES
    val fit = fitRadial(p, span, r0, outer, sizes, center = !isExtended, width)
    out += FanSegment(
        p.id, p.depth, r0, outer, p.a0, p.a1, accent, mix(accent, WHITE, 0.42f + 0.13f * (p.depth - 1)),
        fit?.lines.orEmpty(), fit?.radius ?: ((r0 + outer) / 2), p.more,
    )
    for (c in p.children) addSegments(c, accent, out, width)
}

/** The middle: the name (over two lines when needed), the years, and the partners with theirs, as far as they fit */
private fun centerLines(root: FanPerson, width: TextWidth): List<SizedLine> {
    val nameSize = 6.8f
    val name = root.names.first()
    val nameLines = if (width.mm(name, FanStyle.Name, nameSize) > 2 * CENTER_R - 5) {
        val words = name.split(' ')
        val half = (words.size + 1) / 2
        listOf(words.take(half).joinToString(" "), words.drop(half).joinToString(" ")).filter { it.isNotEmpty() }
    } else listOf(name)
    val lines = nameLines.map { SizedLine(it, FanStyle.Name, nameSize) }.toMutableList()
    if (root.dates.isNotEmpty()) lines += SizedLine(root.dates, FanStyle.Dates, 6f)
    for (partner in root.partners) {
        val size = 5.6f
        val whole = "⚭ " + partner.name + if (partner.dates.isNotEmpty()) "  " + partner.dates else ""
        val more = if (width.mm(whole, FanStyle.Partner, size) <= 2 * CENTER_R - 4) listOf(SizedLine(whole, FanStyle.Partner, size))
        else listOfNotNull(
            SizedLine("⚭ " + partner.short, FanStyle.Partner, size),
            partner.dates.takeIf { it.isNotEmpty() }?.let { SizedLine(it, FanStyle.Dates, size * 0.95f) },
        )
        // As many partners as fit in the disc
        if (centerHeight(lines + more) > 2 * CENTER_R - 6) break
        lines += more
    }
    return lines
}

fun centerHeight(lines: List<SizedLine>): Float = lines.sumOf { (it.size * PT * 1.2f).toDouble() }.toFloat()

/** A color per child of the middle, so neighbours differ, also the last and the first */
private fun childColors(n: Int): List<Long> {
    val k = ACCENTS.size
    return List(n) { i ->
        // n = 4, 7, …: the last would get the color of the first, its neighbour in the circle
        val base = if (n > 1 && i == n - 1 && i % k == 0) ACCENTS[1] else ACCENTS[i % k]
        shade(base, (i / k) * 0.035f)
    }
}

/** [color] mixed with [other]: t = 0 the color, t = 1 the other */
fun mix(color: Long, other: Long, t: Float): Long {
    fun channel(c: Long, shift: Int) = ((c shr shift) and 0xFF).toFloat()
    var result = 0xFF000000
    for (shift in listOf(16, 8, 0)) {
        val a = channel(color, shift)
        val b = channel(other, shift)
        result = result or ((a + (b - a) * t).roundToLong().coerceIn(0, 255) shl shift)
    }
    return result
}

/** [color] with its hue turned by [shift] (0..1) */
fun shade(color: Long, shift: Float): Long {
    if (shift == 0f) return color
    val r = ((color shr 16) and 0xFF) / 255f
    val g = ((color shr 8) and 0xFF) / 255f
    val b = (color and 0xFF) / 255f
    val high = maxOf(r, g, b)
    val low = minOf(r, g, b)
    val l = (high + low) / 2
    if (high == low) return color
    val d = high - low
    val s = if (l > 0.5f) d / (2 - high - low) else d / (high + low)
    var h = when (high) {
        r -> (g - b) / d + (if (g < b) 6 else 0)
        g -> (b - r) / d + 2
        else -> (r - g) / d + 4
    } / 6
    h = ((h + shift) % 1f + 1f) % 1f
    fun hue(p: Float, q: Float, t0: Float): Float {
        val t = (t0 % 1f + 1f) % 1f
        return when {
            t < 1f / 6 -> p + (q - p) * 6 * t
            t < 1f / 2 -> q
            t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6
            else -> p
        }
    }
    val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
    val p = 2 * l - q
    fun byte(c: Float) = (c * 255).roundToLong().coerceIn(0, 255)
    return 0xFF000000 or (byte(hue(p, q, h + 1f / 3)) shl 16) or (byte(hue(p, q, h)) shl 8) or byte(hue(p, q, h - 1f / 3))
}

/** The segment at [radius] (mm) and [angle] (degrees, clockwise from the top); null outside them */
fun FanChartLayout.segmentAt(radius: Float, angle: Float): FanSegment? {
    val a = ((angle % 360f) + 360f) % 360f
    return segments.firstOrNull { radius >= it.r0 && radius < it.r1 && a >= it.a0 && a < it.a1 }
}
