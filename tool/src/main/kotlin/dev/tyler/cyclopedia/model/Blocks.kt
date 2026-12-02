package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.parser.HtmlNode.Element

/** Baseline position of an inline run: ordinary, superscript, or subscript. */
enum class Script { NONE, SUPER, SUB }

/** A run of text with inline styling. */
data class InlineSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val script: Script = Script.NONE,
    /** Secondary color — used for the "[equation not shown]" note and similar asides. */
    val muted: Boolean = false,
    /** Set in the math (serif) face: part of a flat formula drawn as text. */
    val math: Boolean = false,
    /** A formula drawn in two dimensions in place of [text]; [text] is then its one-line reading. */
    val formula: Formula? = null,
    /** In a hatnote: the article title this text opens when tapped. */
    val link: String? = null,
)

/**
 * A formula the reader lays out in two dimensions ([dev.tyler.cyclopedia.math.MathLayout]).
 * [element] is its MathML, [text] a one-line reading for screen readers and
 * plain-text contexts. Equality is identity: MathML trees are large and two
 * formulas are the same only when they are the same object.
 */
class Formula(val element: Element, val display: Boolean, val text: String)

/** List item: its own text spans plus its nested items (any depth, bounded by the extractor). */
data class ListItem(
    val spans: List<InlineSpan>,
    val children: List<ListItem> = emptyList(),
    /** Whether [children] came from an ordered (`<ol>`) list. */
    val childrenOrdered: Boolean = false,
)

/** One line of an infobox card, in source order. */
sealed interface InfoboxEntry {
    /** A label/value pair. [value] may hold `\n` line breaks (one per list item or `<br>`). */
    data class Row(val label: String, val value: String) : InfoboxEntry

    /** A section header spanning the card ("Location", "Personal details"). */
    data class Header(val text: String) : InfoboxEntry

    /** An image or map shown inside the card (portrait, locator map, Kartographer map). */
    data class Media(val figure: Block.Figure) : InfoboxEntry
}

typealias InfoboxRow = InfoboxEntry.Row

/** One table cell. [shade] is the darkness (0 white … 1 black) of the cell's own background color, if it had one. */
data class TableCell(
    val text: String,
    val header: Boolean = false,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val shade: Float? = null,
)

enum class FigureKind { IMAGE, MAP, VIDEO_STILL }

/** A locator-map pin, as fractions of the image's width ([x]) and height ([y]). */
data class Marker(val x: Float, val y: Float)

/**
 * The renderer's entire input vocabulary. Anything the extractor does not
 * recognize is dropped silently — this is a link-stripped reader, not an
 * archival browser.
 */
sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val spans: List<InlineSpan>) : Block
    data class ListBlock(val ordered: Boolean, val items: List<ListItem>) : Block
    data class Blockquote(val spans: List<InlineSpan>) : Block

    /** A note at the head of a section ("Main article: …", "Not to be confused with …"): orients, links nowhere. */
    data class Hatnote(val spans: List<InlineSpan>) : Block

    /** An article message box ("This article needs additional citations"), its text unlinked. */
    data class Banner(val spans: List<InlineSpan>) : Block

    /** Preformatted text (code, verse set in `<pre>`): spaces and line breaks kept, set in monospace. */
    data class Preformatted(val text: String) : Block

    /** A horizontal rule. */
    data object Divider : Block

    data class Figure(
        val src: String,
        val width: Int?,
        val height: Int?,
        val caption: String?,
        val kind: FigureKind = FigureKind.IMAGE,
        /** Pins on a map, as fractions of its width and height. */
        val markers: List<Marker> = emptyList(),
        /** The page's description of the picture, read aloud when there is no caption. */
        val alt: String? = null,
    ) : Block

    /** A tap-to-play clip from Wikimedia Commons. */
    data class Audio(val src: String, val title: String, val caption: String?, val durationSeconds: Int?) : Block

    data class InfoboxCard(val title: String?, val entries: List<InfoboxEntry>) : Block {
        val rows: List<InfoboxRow> get() = entries.filterIsInstance<InfoboxRow>()
    }

    /** A data table; rows are in source order and cells keep their spans. */
    data class Table(val caption: String?, val rows: List<List<TableCell>>) : Block

    /** A display equation: drawn from [formula]; [spans] hold its one-line reading. */
    data class Equation(val spans: List<InlineSpan>, val formula: Formula, val label: String? = null) : Block

    /** A one-line note standing in for something the tool cannot show. */
    data class Notice(val text: String) : Block

    /**
     * Things left out on purpose or because the reader cannot show them —
     * sections, navigation boxes, sidebars, charts — noted where they were.
     * Adjacent ones share one note, one line per kind.
     */
    data class Omission(val items: List<Omitted>) : Block {
        val lines: List<String> get() = Omissions.lines(items)
    }
}

enum class OmissionKind { SECTION, NAVBOX, SIDEBAR, LINKS, CHART, TIMELINE, AUDIO, VIDEO, OTHER }

/** One thing left out; [label] is a section or sidebar title where there is one. */
data class Omitted(val kind: OmissionKind, val label: String = "")

/** The wording of omission notes: plain, in the reader's voice, one line per kind. */
object Omissions {
    private const val TAIL = "shown in this reader."

    fun lines(items: List<Omitted>): List<String> =
        items.groupBy { it.kind }.map { (kind, group) -> line(kind, group) }

    private fun line(kind: OmissionKind, group: List<Omitted>): String {
        val n = group.size
        fun counted(one: String, many: String) = if (n == 1) "$one isn't $TAIL" else "$n $many aren't $TAIL"
        return when (kind) {
            OmissionKind.SECTION -> {
                val names = group.map { it.label }.filter { it.isNotBlank() }
                when {
                    names.size != n -> counted("A section", "sections")
                    n == 1 -> "The ${names[0]} section isn't $TAIL"
                    else -> "The ${names.dropLast(1).joinToString(", ")} and ${names.last()} sections aren't $TAIL"
                }
            }
            OmissionKind.SIDEBAR -> {
                val names = group.map { it.label }.filter { it.isNotBlank() }.map { "“$it”" }
                when {
                    names.size != n -> counted("A sidebar", "sidebars")
                    n == 1 -> "The sidebar ${names[0]} isn't $TAIL"
                    else -> "The sidebars ${names.dropLast(1).joinToString(", ")} and ${names.last()} aren't $TAIL"
                }
            }
            OmissionKind.NAVBOX -> counted("A navigation box", "navigation boxes")
            OmissionKind.LINKS -> counted("A box of links", "boxes of links")
            OmissionKind.CHART -> counted("A chart", "charts")
            OmissionKind.TIMELINE -> counted("A timeline", "timelines")
            OmissionKind.AUDIO -> counted("An audio clip", "audio clips")
            OmissionKind.VIDEO -> counted("A video", "videos")
            OmissionKind.OTHER -> "Part of the article here isn't $TAIL"
        }
    }
}

object Notices {
    const val EQUATION = "Equation not shown: it is too complex to display here."
    const val INLINE_EQUATION = "[equation not shown]"
    const val VIDEO = "Video not shown."
    const val MAP_CREDIT = "Map data © OpenStreetMap contributors"
}
