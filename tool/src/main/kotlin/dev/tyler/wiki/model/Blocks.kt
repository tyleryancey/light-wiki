package dev.tyler.wiki.model

import dev.tyler.wiki.parser.HtmlNode.Element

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
)

/**
 * A formula the reader lays out in two dimensions ([dev.tyler.wiki.math.MathLayout]).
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

    /** A "Not to be confused with …" note: orients the reader, links nowhere. */
    data class Hatnote(val spans: List<InlineSpan>) : Block

    data class Figure(
        val src: String,
        val width: Int?,
        val height: Int?,
        val caption: String?,
        val kind: FigureKind = FigureKind.IMAGE,
        val marker: Marker? = null,
    ) : Block

    /** A tap-to-play clip from Wikimedia Commons. */
    data class Audio(val src: String, val title: String, val caption: String?, val durationSeconds: Int?) : Block

    data class InfoboxCard(val title: String?, val entries: List<InfoboxEntry>) : Block {
        val rows: List<InfoboxRow> get() = entries.filterIsInstance<InfoboxRow>()
    }

    /** A data table; rows are in source order and cells keep their spans. */
    data class Table(val caption: String?, val rows: List<List<TableCell>>) : Block

    /** A display equation: drawn from [formula]; [spans] hold its one-line reading. */
    data class Equation(val spans: List<InlineSpan>, val formula: Formula) : Block

    /** A one-line note standing in for something the tool cannot show. */
    data class Notice(val text: String) : Block
}

object Notices {
    const val EQUATION = "Equation not shown: it is too complex to display here."
    const val INLINE_EQUATION = "[equation not shown]"
    const val VIDEO = "Video not shown."
    const val MAP_CREDIT = "Map data © OpenStreetMap contributors"
}
