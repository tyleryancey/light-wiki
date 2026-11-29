package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNodes
import dev.tyler.cyclopedia.parser.HtmlTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * MathML → one line of text with real super/subscripts. Spans render here as
 * a markup string: ^{…} for superscript runs, _{…} for subscript runs.
 */
class MathLinearTest {

    private fun math(html: String): Element =
        HtmlNodes.findFirst(HtmlTree.parse(html), includeSelf = true) { it.name == "math" }!!

    private fun line(html: String): String? = MathLinear.spans(math(html))?.let(::markup)

    /** Consecutive runs on the same baseline form one group, whatever their italics. */
    private fun markup(spans: List<InlineSpan>): String = buildString {
        var open = Script.NONE
        for (s in spans) {
            if (s.script != open) {
                if (open != Script.NONE) append("}")
                when (s.script) {
                    Script.SUPER -> append("^{")
                    Script.SUB -> append("_{")
                    Script.NONE -> Unit
                }
                open = s.script
            }
            append(s.text)
        }
        if (open != Script.NONE) append("}")
    }

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResource("/fixtures/articles/$name.html")).readText()

    @Test
    fun `the quadratic formula linearizes with fractions, roots and superscripts`() {
        val html = fixture("quadratic-formula")
        val display = Regex("""<math[^>]*display="block"[^>]*>.*?</math>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)!!.value
        assertEquals("x = (−b ± √(b^{2} − 4ac))/(2a),", line(display))
    }

    @Test
    fun `inline polynomial keeps its exponent as a superscript`() {
        val html = """<math class="mwe-math-element mwe-math-element-inline"><mrow><mi>a</mi><msup><mi>x</mi><mrow><mn>2</mn></mrow></msup><mo>+</mo><mi>b</mi><mi>x</mi><mo>+</mo><mi>c</mi><mo>=</mo><mn>0</mn></mrow></math>"""
        assertEquals("ax^{2} + bx + c = 0", line(html))
    }

    @Test
    fun `subscripts and combined scripts`() {
        assertEquals("x_{1}", line("<math><msub><mi>x</mi><mn>1</mn></msub></math>"))
        assertEquals("∑_{i=1}^{n}", line("<math><munderover><mo>∑</mo><mrow><mi>i</mi><mo>=</mo><mn>1</mn></mrow><mi>n</mi></munderover></math>"))
        assertEquals("e_{k}^{2}", line("<math><msubsup><mi>e</mi><mi>k</mi><mn>2</mn></msubsup></math>"))
    }

    @Test
    fun `atomic fraction parts take no parentheses`() {
        assertEquals("a/b", line("<math><mfrac><mi>a</mi><mi>b</mi></mfrac></math>"))
        assertEquals("1/(2π)", line("<math><mfrac><mn>1</mn><mrow><mn>2</mn><mi>π</mi></mrow></mfrac></math>"))
    }

    @Test
    fun `accents combine onto a single-character base`() {
        assertEquals("f\u0302", line("<math><mover><mi>f</mi><mo stretchy=\"true\">^</mo></mover></math>"))
        assertEquals("v\u20D7", line("<math><mover><mi>v</mi><mo>→</mo></mover></math>"))
        assertEquals("a\u0305b\u0305", line("<math><mover><mrow><mi>a</mi><mi>b</mi></mrow><mo>‾</mo></mover></math>"))
    }

    @Test
    fun `unary minus takes no surrounding spaces`() {
        assertEquals("−x + (−y)", line("<math><mrow><mo>−</mo><mi>x</mi><mo>+</mo><mo>(</mo><mo>−</mo><mi>y</mi><mo>)</mo></mrow></math>"))
    }

    @Test
    fun `invisible operators and phantoms contribute nothing`() {
        assertEquals("sin x", line("<math><mi>sin</mi><mo>\u2061</mo><mspace width=\"0.167em\"/><mi>x</mi><mphantom><mi>q</mi></mphantom></math>"))
    }

    @Test
    fun `single-letter identifiers are italic, words are upright`() {
        val spans = MathLinear.spans(math("<math><mi>sin</mi><mi>x</mi></math>"))!!
        assertEquals(listOf(false, true), spans.map { it.italic })
    }

    @Test
    fun `a matrix cannot be linearized`() {
        assertNull(line("<math><mrow><mo>(</mo><mtable><mtr><mtd><mn>1</mn></mtd></mtr></mtable><mo>)</mo></mrow></math>"))
    }

    @Test
    fun `display detection reads the display attribute and class`() {
        assertTrue(MathLinear.isDisplay(math("""<math display="block"><mi>x</mi></math>""")))
        assertTrue(!MathLinear.isDisplay(math("""<math class="mwe-math-element mwe-math-element-inline"><mi>x</mi></math>""")))
    }

    @Test
    fun `every equation in the fourier fixture either linearizes or reports a table`() {
        val tree = HtmlTree.parse(fixture("fourier-transform"))
        var rendered = 0
        var tables = 0
        val stack = ArrayDeque<dev.tyler.cyclopedia.parser.HtmlNode>(listOf(tree))
        while (stack.isNotEmpty()) {
            val n = stack.removeLast() as? Element ?: continue
            if (n.name == "math") {
                val spans = MathLinear.spans(n)
                if (spans == null) {
                    tables++
                    assertTrue(HtmlNodes.findFirst(n) { it.name == "mtable" } != null, "only tables refuse")
                } else {
                    rendered++
                    assertTrue(spans.isNotEmpty(), "a rendered equation is never blank")
                }
                continue
            }
            n.children.forEach(stack::addLast)
        }
        assertEquals(736, rendered + tables)
        assertTrue(rendered > 650, "most of Fourier's equations render: $rendered of 736")
    }

    @Test
    fun `letters already styled by their code point are not slanted again`() {
        val spans = MathLinear.spans(math("<math><mi>𝐅</mi><mo>=</mo><mi>m</mi></math>"))!!
        assertFalse(spans.first { "𝐅" in it.text }.italic)
        assertTrue(spans.first { it.text == "m" }.italic)
    }
}
