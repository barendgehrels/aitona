package org.barend.aitona.charts

import org.barend.aitona.person.displayName
import org.barend.aitona.tree.Genealogy
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

// An ancestor fan (pedigree chart): the selected individual in the middle, the parents around
// them, a generation per ring, the oldest on the outside; the father's side left, the mother's
// right. Each person gets the angle their text needs, and their ancestors at least that, so a
// long single line is not squeezed by the fixed halving of a classic fan. The text runs across
// the ring, along the arc; someone without known parents may have it outwards, in a segment
// that goes on into the empty rings. In millimeters, as printed; the screen scales it.

/** The outer radius */
const val PEDIGREE_RADIUS = 90.5f

/** The radius of the middle disc */
const val PEDIGREE_CENTER_R = 14f

/** The generations shown at most, the middle included: the outer ring has up to 128 ancestors */
const val PEDIGREE_GENERATIONS = 8

/** Room between the text and the edge of a segment */
private const val PAD = 0.7f

/** The font sizes tried, the largest first: the largest whose needs fit the circle */
private val SIZES = listOf(6.2f, 5.8f, 5.4f, 5.0f, 4.7f, 4.4f)

private const val LINE_HEIGHT = 1.18f
private const val SMALLER = 0.88f

/** The marks of a pedigree collapse */
private const val MARKS = "¹²³⁴⁵⁶⁷⁸⁹"

/** A name that says nothing */
private val UNKNOWN = Regex("""^\s*N\.?\s*N\.?\s*$""", RegexOption.IGNORE_CASE)

// The four grandparents' quarters: teal, purple, terracotta, slate
private val QUARTERS = listOf(0xFF1B7F79, 0xFF6B4FA1, 0xFFC8553D, 0xFF4A6582)
private const val WHITE = 0xFFFFFFFF

/** One ancestor; [number] as in a pedigree cart: 1 the middle, 2n the father of n, 2n + 1 the mother */
class Ancestor(
    val id: Int,
    val number: Int,
    /** The name as stored: words joined by an underscore stay together */
    val raw: String,
    val surname: String?,
    val dates: String,
) {
    val depth: Int = Int.SIZE_BITS - number.countLeadingZeroBits()
    val parents = mutableListOf<Ancestor>()
    /** The mark of a pedigree collapse, or empty */
    var mark = ""
        internal set
    internal var need = 0f
    var a0 = 0f
        internal set
    var a1 = 0f
        internal set

    val name: String get() = displayName(raw)

    fun all(): Sequence<Ancestor> = sequence {
        yield(this@Ancestor)
        for (p in parents) yieldAll(p.all())
    }
}

/** Someone who is in the chart more than once: [names] (a couple shares a mark), [count] times */
data class CollapseNote(val mark: String, val names: List<String>, val count: Int)

/** One character of text along an arc: centered at [radius] and [angle], turned by [rotation] (degrees) */
data class Glyph(val text: String, val style: FanStyle, val size: Float, val radius: Float, val angle: Float, val rotation: Float)

/**
 * A segment as it is drawn: [r0] to [r1] (mm), [a0] to [a1] (degrees, clockwise from the top;
 * [a1] may be past 360). The text is either [glyphs] along the arc, or radial [lines] centered
 * at [textRadius].
 */
data class PedigreeSegment(
    val id: Int,
    val number: Int,
    val r0: Float,
    val r1: Float,
    val a0: Float,
    val a1: Float,
    val fill: Long,
    val glyphs: List<Glyph>,
    val lines: List<SizedLine>,
    val textRadius: Float,
)

data class PedigreeChartLayout(
    val rootId: Int,
    val center: List<SizedLine>,
    val centerAccent: Long,
    val segments: List<PedigreeSegment>,
    val notes: List<CollapseNote>,
    /** The generations shown, the middle included */
    val generations: Int,
)

/** The ancestor fan of [rootId]; null when [rootId] is not in the tree */
fun pedigreeChartLayout(genealogy: Genealogy, rootId: Int, width: TextWidth): PedigreeChartLayout? {
    val root = ancestor(genealogy, rootId, 1) ?: return null
    val notes = collapseNotes(root)
    // The largest size whose needs fit the circle; else the smallest, squeezed
    var lay = Rings(root, SIZES.first(), width)
    for (size in SIZES) {
        lay = Rings(root, size, width)
        if (lay.needs(root) <= 360f) break
    }
    val segments = mutableListOf<PedigreeSegment>()
    if (root.parents.isNotEmpty()) {
        // The father's part centered on the left (270°), the mother's on the right
        val first = root.parents.first()
        val part = 360f * first.need / root.need
        val share = if (first.number == 2) part else 360f - part
        val start = 270f - share / 2
        lay.assign(root, start, start + 360f)
        for (p in root.parents) lay.addSegments(p, segments)
    }
    return PedigreeChartLayout(rootId, lay.center(root), mix(QUARTERS[0], QUARTERS[2], 0.5f), segments, notes, lay.depth)
}

/** The father and the mother: the husband and the wife of the first family in which [id] is a natural child */
private fun ancestor(genealogy: Genealogy, id: Int, number: Int): Ancestor? {
    val individual = genealogy[id] ?: return null
    val raw = individual.name?.takeIf { it.isNotBlank() } ?: "N.N."
    val a = Ancestor(id, number, raw, individual.surname, lifeYears(individual))
    if (a.depth >= PEDIGREE_GENERATIONS) return a
    val family = genealogy.birthFamily(id) ?: return a
    for ((parentId, n) in listOf(family.husband to 2 * number, family.wife to 2 * number + 1)) {
        val parent = parentId?.let { ancestor(genealogy, it, n) } ?: continue
        // An unknown name without known parents says nothing: not in the fan
        if (parent.parents.isNotEmpty() || !UNKNOWN.matches(parent.raw)) a.parents += parent
    }
    return a
}

/**
 * The name on one line; then over two lines (the given names, the surname with its prefixes);
 * then the first given name with the surname, on one line and over two.
 */
internal fun nameLines(raw: String, surname: String?): List<List<String>> {
    val words = raw.split(' ').filter { it.isNotBlank() }
    val out = mutableListOf(listOf(displayName(raw.trim())))
    if (words.size < 2) return out
    val k = surnameStart(words, surname)
    val given = words.take(k)
    val family = displayName(words.drop(k).joinToString(" "))
    out += listOf(displayName(given.joinToString(" ")), family)
    if (given.size > 1) {
        out += listOf(displayName(given[0]) + " " + family)
        out += listOf(displayName(given[0]), family)
    }
    return out
}

/** The contents from rich to poor */
internal fun pedigreeCandidates(p: Ancestor): List<List<FanLine>> {
    val every = nameLines(p.raw, p.surname).map { names -> names.dropLast(1) + (names.last() + p.mark) }
    val out = mutableListOf<List<FanLine>>()
    if (p.dates.isNotEmpty()) for (names in every) out += names.map { FanLine(it, FanStyle.Name) } + FanLine(p.dates, FanStyle.Dates)
    for (names in every) out += names.map { FanLine(it, FanStyle.Name) }
    return out
}

/** What the lines leave out, the worst first: the dates (2), a shorter name (1) */
private fun loss(p: Ancestor, lines: List<FanLine>): Int {
    val names = lines.filter { it.style == FanStyle.Name }.joinToString(" ") { it.text }
    val noDates = p.dates.isNotEmpty() && lines.none { it.style == FanStyle.Dates }
    return (if (noDates) 2 else 0) + (if (names != p.name + p.mark) 1 else 0)
}

private fun degrees(radians: Float) = radians * 180f / PI.toFloat()

private fun styleSize(style: FanStyle, size: Float) = if (style == FanStyle.Name) size else size * SMALLER

private class Option(val lines: List<FanLine>, val need: Float, val outer: Float, val isRadial: Boolean, val rings: Int)

/** The layout at one font [size]: the rings are as wide as the deepest generation allows */
private class Rings(root: Ancestor, val size: Float, val width: TextWidth) {
    val depth = root.all().maxOf { it.depth }
    val ring = if (depth > 1) (PEDIGREE_RADIUS - PEDIGREE_CENTER_R) / (depth - 1) else 0f
    val lineHeight = size * PT * LINE_HEIGHT

    fun radii(p: Ancestor): Pair<Float, Float> {
        val r0 = PEDIGREE_CENTER_R + ring * (p.depth - 2)
        return r0 to r0 + ring
    }

    /** (the longest line, the height) in mm */
    fun measure(lines: List<FanLine>): Pair<Float, Float> =
        lines.maxOf { width.em(it.text, it.style.isBold) * styleSize(it.style, size) * PT } to lineHeight * lines.size

    /**
     * Across [rings] rings: the richest content whose lines fit the width of the rings, with the
     * angle it needs; with [span], the richest that fits that angle.
     */
    fun tangential(p: Ancestor, span: Float?, rings: Int): Pair<List<FanLine>, Float>? {
        val (r0, _) = radii(p)
        val r1 = min(PEDIGREE_RADIUS, r0 + rings * ring)
        for (lines in pedigreeCandidates(p)) {
            val (length, height) = measure(lines)
            if (height + 2 * PAD > r1 - r0) continue
            // On arcs: the innermost line is the shortest
            val r = (r0 + r1) / 2 - height / 2
            val need = degrees((length + 2 * PAD) / r)
            if (span == null || need <= span) return lines to need
        }
        return null
    }

    /** Outwards, for someone without known parents: (lines, angle, outer radius) */
    fun radial(p: Ancestor, span: Float?): Triple<List<FanLine>, Float, Float>? {
        val (r0, _) = radii(p)
        for (lines in pedigreeCandidates(p)) {
            val (length, height) = measure(lines)
            val r1 = r0 + PAD + length + PAD
            if (r1 > PEDIGREE_RADIUS + 0.01f) continue
            val need = degrees((height + 2 * PAD) / (r0 + PAD))
            if (span == null || need <= span) return Triple(lines, need, r1)
        }
        return null
    }

    /** Each way to show [p], the best first: the richest content; then across one ring, more rings, outwards */
    fun options(p: Ancestor, span: Float): List<Option> {
        val out = mutableListOf<Option>()
        val (r0, r1) = radii(p)
        for (rings in if (p.parents.isEmpty()) 1..3 else 1..1) {
            if (rings > 1 && r0 + rings * ring > PEDIGREE_RADIUS + 0.01f) break
            tangential(p, span, rings)?.let { (lines, need) -> out += Option(lines, need, r0 + rings * ring, false, rings) }
        }
        if (p.parents.isEmpty()) {
            radial(p, span)?.let { (lines, need, outer) -> out += Option(lines, need, max(r1, outer), true, 9) }
        }
        // What it shows first (a name over two lines shows as much), then the room it takes
        return out.sortedWith(compareBy<Option>({ loss(p, it.lines) }, { it.rings }, { it.lines.size }))
    }

    fun ownNeed(p: Ancestor): Float {
        if (p.depth == 1) return 0f
        val first = tangential(p, null, 1)
        var best = first?.second ?: Float.MAX_VALUE
        var bestLines = first?.first
        if (p.parents.isEmpty()) {
            // More rings: less angle, unless that content is poorer
            for (rings in 2..3) {
                val (lines, need) = tangential(p, null, rings) ?: continue
                if (need < best && (bestLines == null || loss(p, lines) <= loss(p, bestLines))) {
                    best = need
                    bestLines = lines
                }
            }
            // Radial is better when it needs less, by a margin: tangential reads easier
            radial(p, null)?.let { if (it.second * 1.6f < best) best = it.second }
        }
        if (best == Float.MAX_VALUE) best = radial(p, null)?.second ?: 90f
        return best
    }

    fun needs(p: Ancestor): Float {
        p.need = max(ownNeed(p), p.parents.sumOf { needs(it).toDouble() }.toFloat())
        return p.need
    }

    fun assign(p: Ancestor, a0: Float, a1: Float) {
        p.a0 = a0
        p.a1 = a1
        val total = p.parents.sumOf { it.need.toDouble() }.toFloat()
        var a = a0
        for (q in p.parents) {
            // Clockwise: the father first, so the line of fathers runs along the bottom left
            val span = (a1 - a0) * q.need / total
            assign(q, a, a + span)
            a += span
        }
    }

    fun addSegments(p: Ancestor, out: MutableList<PedigreeSegment>) {
        val (r0, r1) = radii(p)
        val span = p.a1 - p.a0
        val mid = (p.a0 + p.a1) / 2
        val best = options(p, span).firstOrNull()
        val outer = best?.outer ?: r1
        val sized = best?.lines.orEmpty().map { SizedLine(it.text, it.style, styleSize(it.style, size)) }
        out += when {
            best == null -> PedigreeSegment(p.id, p.number, r0, outer, p.a0, p.a1, fillOf(p), emptyList(), emptyList(), (r0 + outer) / 2)
            best.isRadial -> {
                val (length, _) = measure(best.lines)
                PedigreeSegment(p.id, p.number, r0, outer, p.a0, p.a1, fillOf(p), emptyList(), sized, r0 + PAD + length / 2)
            }
            else -> PedigreeSegment(p.id, p.number, r0, outer, p.a0, p.a1, fillOf(p), arcGlyphs(sized, (r0 + outer) / 2, mid), emptyList(), (r0 + outer) / 2)
        }
        for (q in p.parents) addSegments(q, out)
    }

    /**
     * The lines along arcs around [rm], readable: clockwise in the upper half (the first line
     * outside), counterclockwise in the lower half (the first line inside)
     */
    fun arcGlyphs(lines: List<SizedLine>, rm: Float, mid: Float): List<Glyph> {
        val height = lineHeight * lines.size
        val m = ((mid % 360f) + 360f) % 360f
        val upright = !(m > 90f && m < 270f)
        val out = mutableListOf<Glyph>()
        for ((k, line) in lines.withIndex()) {
            val down = (k + 0.5f) * lineHeight
            val r = if (upright) rm + height / 2 - down else rm - height / 2 + down
            val isBold = line.style.isBold
            val total = width.em(line.text, isBold) * line.size * PT
            for ((i, ch) in line.text.withIndex()) {
                if (ch == ' ') continue
                val at = width.em(line.text.substring(0, i), isBold) * line.size * PT +
                    width.em(ch.toString(), isBold) * line.size * PT / 2 - total / 2
                val a = mid + degrees(at / r) * (if (upright) 1 else -1)
                out += Glyph(ch.toString(), line.style, line.size, r, a, if (upright) a else a + 180f)
            }
        }
        return out
    }

    /** The middle: the name over two lines when it has more than one word, and the years */
    fun center(root: Ancestor): List<SizedLine> {
        val forms = nameLines(root.raw, root.surname)
        val names = forms[if (forms.size > 1) 1 else 0]
        return names.map { SizedLine(it, FanStyle.Name, size * 1.15f) } +
            listOfNotNull(root.dates.takeIf { it.isNotEmpty() }?.let { SizedLine(it, FanStyle.Dates, size * 1.15f * SMALLER) })
    }
}

/** 0..3: the grandparent whose quarter [p] is in; null for the middle and the parents */
private fun quarterOf(p: Ancestor): Int? = if (p.depth < 3) null else (p.number shr (p.depth - 3)) - 4

private fun fillOf(p: Ancestor): Long {
    val quarter = quarterOf(p) ?: return mix(QUARTERS[if (p.number == 2) 0 else 2], WHITE, 0.22f)
    return mix(QUARTERS[quarter], WHITE, min(0.82f, 0.38f + 0.06f * (p.depth - 3)))
}

/**
 * A pedigree collapse: who is in the fan more than once gets a mark, where their child is there
 * once (their own ancestors are then there more than once too); a couple shares a mark.
 */
private fun collapseNotes(root: Ancestor): List<CollapseNote> {
    val places = root.all().groupBy { it.id }
    val byNumber = root.all().associateBy { it.number }
    val twice = places.filterValues { it.size > 1 }.keys
    val groups = LinkedHashMap<List<Int>, MutableList<Int>>()
    for (id in twice) {
        val children = places.getValue(id).mapNotNull { byNumber[it.number / 2]?.id }
        if (children.all { it in twice }) continue
        groups.getOrPut(children.distinct().sorted()) { mutableListOf() } += id
    }
    fun first(id: Int) = places.getValue(id).minOf { it.number }
    return groups.values.sortedBy { persons -> persons.minOf(::first) }.zip(MARKS.toList()).map { (persons, mark) ->
        persons.sortBy(::first)
        for (id in persons) for (p in places.getValue(id)) p.mark = mark.toString()
        CollapseNote(mark.toString(), persons.map { places.getValue(it).first().name }, places.getValue(persons.first()).size)
    }
}

/** The segment at [radius] (mm) and [angle] (degrees, clockwise from the top); null outside them */
fun PedigreeChartLayout.segmentAt(radius: Float, angle: Float): PedigreeSegment? = segments.firstOrNull {
    radius >= it.r0 && radius < it.r1 && (((angle - it.a0) % 360f) + 360f) % 360f < it.a1 - it.a0
}
