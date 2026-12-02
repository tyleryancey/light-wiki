package dev.tyler.cyclopedia.ui.render

import dev.tyler.cyclopedia.model.Block

/**
 * Pure-JVM typography decisions for the article renderer, carrying the May
 * `article.css` hierarchy onto native text (base 18 / 1.6, headings 1.25,
 * h2 1.35em · h3 1.15em · h4 1.02em, lead 1.05em, captions 0.85em) and the
 * A/A reader scale (80–180 step 10, default 110).
 */
object ArticleTypography {

    const val BASE_SP = 18f
    const val BODY_LINE_HEIGHT = 1.6f
    const val HEADING_LINE_HEIGHT = 1.25f

    const val SCALE_MIN = 80
    const val SCALE_MAX = 180
    const val SCALE_STEP = 10

    /** Tyler amendment 2026-07-29: open at the smallest size (was the May D6 110). */
    const val SCALE_DEFAULT = SCALE_MIN

    fun headingEm(level: Int): Float = when (level) {
        2 -> 1.35f
        3 -> 1.15f
        4 -> 1.02f
        else -> 1.0f // h5/h6: bold body size — a heading never reads smaller than the text under it
    }

    /** h6 shares h5's size, so it is told apart by italics. */
    fun headingItalic(level: Int): Boolean = level >= 6

    /** Superscript and subscript runs, relative to their line (css `font-size: smaller`). */
    const val SCRIPT_EM = 0.75f

    /** Display equations, relative to body text. */
    const val EQUATION_EM = 1.05f

    /** Room above a display equation, so its top limits clear the prose. */
    const val EQUATION_SPACING_EM = 0.3f

    /** Gap between a display equation and its number ("(Eq.1)") at the right. */
    const val EQUATION_LABEL_GAP_EM = 0.6f

    const val LEAD_EM = 1.05f
    const val BODY_EM = 1.0f
    const val CAPTION_EM = 0.85f

    fun spFor(em: Float, scalePercent: Int): Float = BASE_SP * em * scalePercent / 100f

    fun stepUp(scalePercent: Int): Int =
        ((scalePercent / SCALE_STEP) * SCALE_STEP + SCALE_STEP).coerceAtMost(SCALE_MAX)

    fun stepDown(scalePercent: Int): Int =
        (((scalePercent + SCALE_STEP - 1) / SCALE_STEP) * SCALE_STEP - SCALE_STEP).coerceAtLeast(SCALE_MIN)

    /** Index of the lead paragraph (the first Paragraph block), or -1. */
    fun leadIndex(blocks: List<Block>): Int = blocks.indexOfFirst { it is Block.Paragraph }

    // Spacing, in ems of the relevant text size — the May css is em-based
    // throughout ("sizes stay relative" under the reader control), so block
    // spacing must scale with A/A too (M5 review findings 1 & 3).
    const val PARAGRAPH_SPACING_EM = 0.9f
    const val HEADING_TOP_EM = 1.5f
    const val HEADING_BOTTOM_EM = 0.45f
    const val LIST_INDENT_EM = 1.35f
    const val LIST_ITEM_SPACING_EM = 0.22f
    const val MARKER_GUTTER_EM = 1.5f
    const val BLOCKQUOTE_INSET_EM = 0.78f
    const val INFOBOX_EM = 0.95f // css: table.infobox { font-size: 0.95em }
    const val TABLE_CELL_MIN_EM = 6f // simplified grid: readable min column
    const val TABLE_COLUMN_MIN_EM = 2.5f // aligned grid: narrowest a shared column may be
    const val TABLE_COLUMN_MAX_EM = 14f // widest before a cell wraps
}
