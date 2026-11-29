package dev.tyler.cyclopedia.ui.render

import dev.tyler.cyclopedia.model.Formula
import dev.tyler.cyclopedia.model.InlineSpan

/**
 * Running text that holds display equations (a quote, a list item) as
 * segments: each display formula on a line of its own, where it gets the
 * display rules (shrink to 70%, then scroll), and the text between it as
 * ordinary lines. Pure JVM, so the split is tested without a device.
 */
object RichSegments {

    sealed interface Segment {
        data class Text(val spans: List<InlineSpan>) : Segment
        data class Display(val formula: Formula) : Segment
    }

    fun split(spans: List<InlineSpan>): List<Segment> {
        val out = ArrayList<Segment>()
        val run = ArrayList<InlineSpan>()
        fun flush() {
            val text = trimmed(run)
            if (text.isNotEmpty()) out.add(Segment.Text(text))
            run.clear()
        }
        for (span in spans) {
            val formula = span.formula
            if (formula != null && formula.display) {
                flush()
                out.add(Segment.Display(formula))
            } else {
                run.add(span)
            }
        }
        flush()
        return out
    }

    /** [spans] without the spaces and line breaks at either edge (a drawn formula is never trimmed). */
    private fun trimmed(spans: List<InlineSpan>): List<InlineSpan> {
        val out = spans.toMutableList()
        while (out.isNotEmpty() && out.first().formula == null) {
            val text = out.first().text.trimStart(' ', '\n')
            if (text.isNotEmpty()) {
                out[0] = out.first().copy(text = text)
                break
            }
            out.removeAt(0)
        }
        while (out.isNotEmpty() && out.last().formula == null) {
            val text = out.last().text.trimEnd(' ', '\n')
            if (text.isNotEmpty()) {
                out[out.lastIndex] = out.last().copy(text = text)
                break
            }
            out.removeAt(out.lastIndex)
        }
        return out
    }
}
