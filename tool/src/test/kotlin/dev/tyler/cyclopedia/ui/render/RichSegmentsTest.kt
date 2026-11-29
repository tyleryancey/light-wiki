package dev.tyler.cyclopedia.ui.render

import dev.tyler.cyclopedia.model.Formula
import dev.tyler.cyclopedia.model.InlineSpan
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class RichSegmentsTest {

    private fun formula(display: Boolean) = Formula(Element("math"), display = display, text = "a = b")

    private fun texts(segment: RichSegments.Segment): String = when (segment) {
        is RichSegments.Segment.Text -> segment.spans.joinToString("|") { it.text }
        is RichSegments.Segment.Display -> "<${segment.formula.text}>"
    }

    @Test
    fun `text with no display formula stays one segment`() {
        val inline = formula(display = false)
        val spans = listOf(InlineSpan("Here "), InlineSpan("a = b", formula = inline), InlineSpan(" holds."))
        val segments = RichSegments.split(spans)
        assertEquals(listOf("Here |a = b| holds."), segments.map(::texts))
    }

    @Test
    fun `a display formula stands on its own line between the text around it`() {
        val display = formula(display = true)
        val spans = listOf(InlineSpan("Iterate: "), InlineSpan("a = b", formula = display), InlineSpan(" until done."))
        val segments = RichSegments.split(spans)
        assertEquals(listOf("Iterate:", "<a = b>", "until done."), segments.map(::texts))
        assertSame(display, (segments[1] as RichSegments.Segment.Display).formula)
    }

    @Test
    fun `line breaks and spaces at a display formula's edges are dropped, empty text with them`() {
        val d1 = formula(display = true)
        val d2 = formula(display = true)
        val spans = listOf(
            InlineSpan("a = b", formula = d1),
            InlineSpan("\n"),
            InlineSpan("a = b", formula = d2),
            InlineSpan("\nthen ", italic = true),
            InlineSpan("stop"),
        )
        val segments = RichSegments.split(spans)
        assertEquals(listOf("<a = b>", "<a = b>", "then |stop"), segments.map(::texts))
    }
}
