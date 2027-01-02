package org.barend.aitona.charts

import org.barend.aitona.person.displayName
import org.barend.aitona.tree.Genealogy
import org.barend.aitona.tree.TreeEvent
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.tree.TreeIndividual
import org.barend.aitona.tree.TreePortrait
import kotlin.math.max
import kotlin.math.min
import org.barend.aitona.foundation.displayedDate

// The family chart: the selected individual at the top, their descendants below, a generation
// per row. Each card is someone with all their partners: person | partner 1 | partner 2 | …,
// each with a photo (their portrait) and a caption; the children of a marriage hang from that
// partner's photo. In millimeters, as printed; the screen scales it, so does the SVG later.

/** The generations shown by default, and the choice */
const val FAMILY_GENERATIONS = 5
val FAMILY_GENERATION_CHOICE = 2..6

/** A photo: 3 by 4 */
const val PHOTO_W = 15f
const val PHOTO_H = 20f

/** Room around a photo in its slot, and inside a card */
private const val SLOT_PAD = 1.5f
private const val CARD_PAD = 1f

/** A person in a card: the photo with its caption */
const val SLOT_W = PHOTO_W + 2 * SLOT_PAD

/** Between the photo and the caption */
private const val CAPTION_GAP = 1f

/** Between the cards (and blocks of children) next to each other, and between the rows */
private const val H_GAP = 4f
private const val V_GAP = 12f

/** The text sizes (points), the smallest a long date shrinks to, and the line height relative to them */
private const val NAME_SIZE = 5.5f
private const val DATE_SIZE = 5f
private const val MARRIED_SIZE = 4.5f
private const val MIN_DATE_SIZE = 3.5f
private const val LINE_HEIGHT = 1.18f

private fun lineHeight(size: Float) = size * PT * LINE_HEIGHT

/** The lines of a partner's marriages and divorces: at most this many; more are put together in the last */
private const val FAMILY_LINES = 2

/** Two lines of name, birth, death, and the marriages and divorces of a partner */
private val CAPTION_H = 2 * lineHeight(NAME_SIZE) + 2 * lineHeight(DATE_SIZE) + FAMILY_LINES * lineHeight(MARRIED_SIZE)

/** The height of every card */
val CARD_H = 2 * CARD_PAD + SLOT_PAD + PHOTO_H + CAPTION_GAP + CAPTION_H + SLOT_PAD


/** A person in a card: [x], [y] the upper left corner of the slot; the photo is at the top of it */
data class FamilySlot(
    val id: Int,
    val x: Float,
    val y: Float,
    val portrait: TreePortrait?,
    /** The name (one or two lines), birth, death, and for a partner the marriages and divorces */
    val lines: List<SizedLine>,
    /** "M", "F" or another, for the empty photo */
    val sex: String?,
) {
    val photoX: Float get() = x + SLOT_PAD
    val photoY: Float get() = y + SLOT_PAD
    val captionTop: Float get() = photoY + PHOTO_H + CAPTION_GAP
    val centerX: Float get() = x + SLOT_W / 2
}

/** A card: someone and their partners; [more]: children not shown (beyond the last generation) */
data class FamilyCard(val x: Float, val y: Float, val w: Float, val slots: List<FamilySlot>, val more: Int = 0) {
    val h: Float get() = CARD_H
}

/** A child in a text card, [y] its first line */
data class GroupEntry(val id: Int, val y: Float, val lines: List<SizedLine>)

/** Children without partner, children and portrait, together in one text card */
data class GroupCard(val x: Float, val y: Float, val w: Float, val h: Float, val entries: List<GroupEntry>)

/** A connector: a straight line */
data class FamilyLine(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

data class FamilyChartLayout(
    val rootId: Int,
    val width: Float,
    val height: Float,
    val cards: List<FamilyCard>,
    val groups: List<GroupCard>,
    val lines: List<FamilyLine>,
) {
    /** Who is at ([x], [y]): someone's slot, or a line of a text card; null elsewhere */
    fun idAt(x: Float, y: Float): Int? {
        for (card in cards) {
            if (x < card.x || x > card.x + card.w || y < card.y || y > card.y + card.h) continue
            return card.slots.firstOrNull { x >= it.x && x <= it.x + SLOT_W }?.id
        }
        for (group in groups) {
            if (x < group.x || x > group.x + group.w || y < group.y || y > group.y + group.h) continue
            return group.entries.lastOrNull { y >= it.y }?.id ?: group.entries.firstOrNull()?.id
        }
        return null
    }

    /** The portraits in the chart, once each */
    val portraits: List<TreePortrait> get() = cards.flatMap { card -> card.slots.mapNotNull { it.portrait } }.distinct()
}

/**
 * Birth and death, the dates as written (like the marriage): "* 12 May 1850", "† ABT 1910";
 * a bare "†" when they died at a date not known; nothing for what is not known.
 */
fun familyDates(individual: TreeIndividual): List<String> = listOfNotNull(
    individual.birth?.date?.trim()?.takeIf { it.isNotEmpty() }?.let { "* ${displayedDate(it)}" },
    individual.death?.let { death -> death.date?.trim()?.takeIf { it.isNotEmpty() }?.let { "† ${displayedDate(it)}" } ?: "†" },
)

/**
 * The marriages ("⚭ 12 May 1875") and divorces ("÷ 3 Jan 1880") of a family, as the dates are
 * written; a bare symbol without a date. At most FAMILY_LINES texts: more are joined in the last.
 */
fun familyEventTexts(family: TreeFamily?): List<String> {
    val texts = family?.let { f ->
        f.marriages.map { marriedSymbol("⚭", it) } + f.divorces.map { marriedSymbol("÷", it) }
    }.orEmpty()
    return if (texts.size <= FAMILY_LINES) texts else texts.take(FAMILY_LINES - 1) + texts.drop(FAMILY_LINES - 1).joinToString(" ")
}

private fun marriedSymbol(symbol: String, event: TreeEvent): String =
    event.date?.trim()?.takeIf { it.isNotEmpty() }?.let { "$symbol ${displayedDate(it)}" } ?: symbol

/**
 * The chart of [rootId] and their descendants, [generations] rows deep; null for an unknown
 * individual. [width] measures the texts, to choose how much of a name fits.
 */
fun familyLayout(genealogy: Genealogy, rootId: Int, width: TextWidth, generations: Int = FAMILY_GENERATIONS): FamilyChartLayout? {
    if (genealogy[rootId] == null) return null
    val builder = FamilyBuilder(genealogy, width, generations.coerceIn(FAMILY_GENERATION_CHOICE))
    val root = builder.person(rootId, 0)
    val rowTops = builder.rowTops()
    val out = Placed()
    builder.place(root, 0f, rowTops, out)
    return FamilyChartLayout(
        rootId,
        width = root.width,
        height = rowTops.last() - V_GAP,
        cards = out.cards,
        groups = out.groups,
        lines = out.lines,
    )
}

/** What [FamilyBuilder.place] makes */
private class Placed {
    val cards = mutableListOf<FamilyCard>()
    val groups = mutableListOf<GroupCard>()
    val lines = mutableListOf<FamilyLine>()
}

/** Someone with their partners and, per marriage, the children (as subtrees, then a text card) */
private class PersonNode(
    val id: Int,
    val depth: Int,
    val partners: List<Int?>,
    val families: List<List<ChildNode>>,
    val more: Int,
) {
    val cardWidth: Float = (1 + partners.count { it != null }) * SLOT_W + 2 * CARD_PAD

    /** The width of the children of each family, side by side */
    val familyWidths: List<Float> = families.map { children -> children.sumOf { it.width.toDouble() }.toFloat() + H_GAP * max(0, children.size - 1) }
    val childrenWidth: Float = familyWidths.filter { it > 0f }.let { w -> w.sum() + H_GAP * max(0, w.size - 1) }
    val width: Float = max(cardWidth, childrenWidth)
}

private sealed interface ChildNode {
    val width: Float
}

private class Subtree(val node: PersonNode) : ChildNode {
    override val width: Float get() = node.width
}

private class Group(val ids: List<Int>, val entries: List<List<SizedLine>>, override val width: Float, val height: Float, val depth: Int) : ChildNode

private class FamilyBuilder(private val genealogy: Genealogy, private val textWidth: TextWidth, private val generations: Int) {
    /** The height of each row: the cards, or a taller text card */
    private val rowHeights = FloatArray(generations) { CARD_H }

    fun person(id: Int, depth: Int): PersonNode {
        val familyIds = genealogy.partnerFamilyIds(id)
        // A family without a partner hangs from the person: no slot of its own
        val partners = familyIds.map { genealogy.partnerIn(it, id) }
        val last = depth == generations - 1
        val families = if (last) emptyList() else familyIds.map { children(it, depth + 1) }
        val more = if (last) genealogy.children(id).size else 0
        return PersonNode(id, depth, partners, families, more)
    }

    /** The children of a family by birth: the subtrees, then those without partner, children or portrait together */
    private fun children(familyId: Int, depth: Int): List<ChildNode> {
        val ids = genealogy.childrenOf(familyId).distinct()
            .sortedWith(compareBy({ genealogy[it]?.birth?.sortDate == null }, { genealogy[it]?.birth?.sortDate }))
        val (grouped, full) = ids.partition { id ->
            genealogy.partnerFamilyIds(id).isEmpty() && genealogy[id]?.portrait == null
        }
        val nodes = full.map<Int, ChildNode> { Subtree(person(it, depth)) }.toMutableList()
        if (grouped.isNotEmpty()) nodes += group(grouped, depth)
        return nodes
    }

    private fun group(ids: List<Int>, depth: Int): Group {
        val entries = ids.map { id ->
            val individual = genealogy[id]
            val name = displayName(individual?.name?.takeIf { it.isNotBlank() } ?: "?")
            listOf(SizedLine(name, FanStyle.Name, NAME_SIZE)) +
                individual?.let(::familyDates).orEmpty().map { SizedLine(it, FanStyle.Dates, DATE_SIZE) }
        }
        val textW = entries.flatten().maxOf { measure(it) }
        val height = 2 * CARD_PAD + 2 * SLOT_PAD + entries.sumOf { entryHeight(it).toDouble() }.toFloat()
        rowHeights[depth] = max(rowHeights[depth], height)
        return Group(ids, entries, max(SLOT_W, textW + 2 * (CARD_PAD + SLOT_PAD)), height, depth)
    }

    /** The top of each row, and after the last one where the chart ends (with a gap) */
    fun rowTops(): List<Float> = rowHeights.runningFold(0f) { top, h -> top + h + V_GAP }

    private fun measure(line: SizedLine) = textWidth.em(line.text, line.style.isBold) * line.size * PT

    /** [text] at [size], smaller when it is wider than [room] (down to MIN_DATE_SIZE) */
    private fun fitted(text: String, size: Float, room: Float): SizedLine {
        val line = SizedLine(text, FanStyle.Dates, size)
        val w = measure(line)
        return if (w <= room) line else line.copy(size = max(MIN_DATE_SIZE, size * room / w))
    }

    /** The caption of a slot: the name in at most two lines that fit, birth, death, and the marriages of a partner */
    private fun caption(individual: TreeIndividual?, events: List<String>): List<SizedLine> {
        val room = SLOT_W - 0.5f
        val raw = individual?.name?.takeIf { it.isNotBlank() } ?: "?"
        val candidates = nameLines(raw, individual?.surname).filter { it.size <= 2 }
        val names = candidates.firstOrNull { lines -> lines.all { measure(SizedLine(it, FanStyle.Name, NAME_SIZE)) <= room } }
            ?: candidates.last()
        val nameLines = names.map { SizedLine(it, FanStyle.Name, NAME_SIZE) }
        val dates = individual?.let(::familyDates).orEmpty().map { fitted(it, DATE_SIZE, room) }
        return nameLines + dates + events.map { fitted(it, MARRIED_SIZE, room) }
    }

    /**
     * Places [node] in the space from [left] on, as wide as its subtree: the card centered over
     * its children, the children of each marriage from that partner's photo.
     */
    fun place(node: PersonNode, left: Float, rowTops: List<Float>, out: Placed) {
        val top = rowTops[node.depth]
        val cardX = left + (node.width - node.cardWidth) / 2
        val partnerSlots = node.partners.withIndex().filter { it.value != null }
        val familyIds = genealogy.partnerFamilyIds(node.id)
        val slots = mutableListOf(slot(node.id, cardX + CARD_PAD, top + CARD_PAD, emptyList()))
        val slotOfFamily = IntArray(node.partners.size) { 0 }
        for ((n, indexed) in partnerSlots.withIndex()) {
            val (family, partner) = indexed
            val events = familyEventTexts(genealogy.family(familyIds[family]))
            slots += slot(partner!!, cardX + CARD_PAD + (n + 1) * SLOT_W, top + CARD_PAD, events)
            slotOfFamily[family] = n + 1
        }
        out.cards += FamilyCard(cardX, top, node.cardWidth, slots, node.more)

        // The children: the families side by side, centered under the card
        var x = left + (node.width - node.childrenWidth) / 2
        val cardBottom = top + CARD_H
        var bar = 0
        for ((family, children) in node.families.withIndex()) {
            if (children.isEmpty()) continue
            val from = slots[slotOfFamily[family]].centerX
            val tops = mutableListOf<Float>()
            for (child in children) {
                when (child) {
                    is Subtree -> {
                        place(child.node, x, rowTops, out)
                        // To the person of the child's card, not its partners
                        tops += x + (child.width - child.node.cardWidth) / 2 + CARD_PAD + SLOT_W / 2
                    }
                    is Group -> {
                        val groupTop = rowTops[child.depth]
                        out.groups += GroupCard(x, groupTop, child.width, child.height, entries(child, groupTop))
                        tops += x + child.width / 2
                    }
                }
                x += child.width + H_GAP
            }
            // Several marriages: their bars at a different height, so they don't run into each other
            val barY = cardBottom + V_GAP * (0.4f + 0.15f * (bar++ % 3))
            val childTop = rowTops[node.depth + 1]
            out.lines += FamilyLine(from, cardBottom, from, barY)
            out.lines += FamilyLine(min(from, tops.first()), barY, max(from, tops.last()), barY)
            for (t in tops) out.lines += FamilyLine(t, barY, t, childTop)
        }
    }

    private fun entries(group: Group, top: Float): List<GroupEntry> {
        var y = top + CARD_PAD + SLOT_PAD
        return group.ids.zip(group.entries).map { (id, lines) ->
            GroupEntry(id, y, lines).also { y += entryHeight(lines) }
        }
    }

    private fun slot(id: Int, x: Float, y: Float, events: List<String>): FamilySlot {
        val individual = genealogy[id]
        return FamilySlot(id, x, y, individual?.portrait, caption(individual, events), individual?.sex)
    }
}

/** A child in a text card: its lines */
private fun entryHeight(lines: List<SizedLine>) = lines.sumOf { lineHeight(it.size).toDouble() }.toFloat()
