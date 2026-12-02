package dev.tyler.cyclopedia.math

import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlTree
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MathLayoutTest {

    /** Every character is half an em wide (a space a quarter), 0.7 em above the baseline and 0.2 em below. */
    private open class Fake : MathMetrics {
        override fun measure(text: String, sizePx: Float, italic: Boolean, bold: Boolean): TextBox {
            val w = text.sumOf { if (it == ' ') 0.25 else 0.5 }.toFloat() * sizePx
            return TextBox(w, 0.7f * sizePx, 0.2f * sizePx)
        }
    }

    private val metrics = Fake()
    private val size = 100f
    private val rule = 4.5f

    private fun math(inner: String, display: Boolean = false): Element {
        val html = if (display) "<math display=\"block\">$inner</math>" else "<math>$inner</math>"
        return all(HtmlTree.parse(html), "math").single()
    }

    private fun all(root: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        val stack = ArrayDeque<Element>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val e = stack.removeLast()
            if (e.name == name) out.add(e)
            for (c in e.children.reversed()) if (c is Element) stack.addLast(c)
        }
        return out
    }

    private fun layout(inner: String, display: Boolean = false, m: MathMetrics = metrics): MathBox =
        assertNotNull(MathLayout.layout(math(inner, display), size, m), "laid out: $inner")

    private fun MathBox.glyphs(text: String) = ops.filterIsInstance<MathOp.Glyph>().filter { it.text == text }
    private fun MathBox.glyph(text: String) = glyphs(text).single()
    private fun MathBox.rules() = ops.filterIsInstance<MathOp.Rule>()
    private fun MathBox.strokes() = ops.filterIsInstance<MathOp.Stroke>()
    private val MathOp.Glyph.top get() = baseline - 0.7f * size
    private val MathOp.Glyph.bottom get() = baseline + 0.2f * size
    private val MathOp.Glyph.right get() = x + 0.5f * size * text.length

    // --- Fractions -----------------------------------------------------------------

    @Test
    fun fractionStacksOnTheAxis() {
        val b = layout("<mfrac><mi>a</mi><mi>b</mi></mfrac>")
        val bar = b.rules().single()
        assertEquals(-25f, bar.top + bar.height / 2f, 0.01f, "the bar sits on the math axis")
        assertTrue(b.glyph("a").bottom <= bar.top, "numerator clears the bar")
        assertTrue(b.glyph("b").top >= bar.top + bar.height, "denominator clears the bar")
        assertEquals(71f, b.glyph("a").size, 0.01f, "inline fractions set their parts a script size down")
    }

    @Test
    fun displayFractionKeepsTextSize() {
        val b = layout("<mfrac><mi>a</mi><mi>b</mi></mfrac>", display = true)
        assertEquals(100f, b.glyph("a").size, 0.01f)
        val bar = b.rules().single()
        assertTrue(bar.top - b.glyph("a").bottom >= 3f * rule - 0.01f, "display fractions keep three rules of clearance")
    }

    @Test
    fun binomialHasNoBar() {
        val b = layout("<mfrac linethickness=\"0\"><mi>n</mi><mi>k</mi></mfrac>")
        assertTrue(b.rules().isEmpty())
        assertTrue(b.glyph("n").bottom < b.glyph("k").top)
    }

    // --- Scripts and limits ------------------------------------------------------------

    @Test
    fun sumLimitsStackInDisplayAndSitBesideInline() {
        val src = "<munderover><mo>∑</mo><mrow><mi>i</mi><mo>=</mo><mn>1</mn></mrow><mi>n</mi></munderover><mi>x</mi>"
        val d = layout(src, display = true)
        val sum = d.glyph("∑")
        val n = d.glyph("n")
        assertEquals(145f, sum.size, 0.01f, "display sums are larger")
        assertTrue(n.bottom <= sum.top, "upper limit above the sign")
        assertEquals(sum.x + sum.size / 4f, n.x + n.size / 4f, 0.5f, "limits are centered on the sign")
        assertTrue(d.glyph("i").top >= sum.bottom, "lower limit below the sign")

        val inline = layout(src)
        val s2 = inline.glyph("∑")
        assertTrue(inline.glyph("n").x >= s2.right, "inline limits move to the side")
    }

    @Test
    fun superscriptAndSubscriptNeverTouch() {
        val b = layout("<msubsup><mi>x</mi><mi>i</mi><mn>2</mn></msubsup>")
        val gap = b.glyph("i").top - b.glyph("2").bottom
        assertTrue(gap >= 4f * rule - 0.01f, "gap $gap")
        assertTrue(b.glyph("2").x >= b.glyph("x").right)
        assertTrue(b.glyph("i").x >= b.glyph("x").right - 0.01f)
    }

    @Test
    fun superscriptRisesAboveTheBaseline() {
        val b = layout("<msup><mi>e</mi><mi>x</mi></msup>")
        assertEquals(-36.3f, b.glyph("x").baseline, 0.01f)
    }

    @Test
    fun integralScriptsHugTheSign() {
        val b = layout("<msubsup><mo>∫</mo><mi>a</mi><mi>b</mi></msubsup>", display = true)
        val sign = b.glyph("∫")
        assertEquals(180f, sign.size, 0.01f)
        assertTrue(b.glyph("b").x > b.glyph("a").x, "the upper limit leans right with the sign")
        assertTrue(b.glyph("b").baseline < b.glyph("a").baseline)
    }

    @Test
    fun prescriptsGoBeforeTheBase() {
        val b = layout(
            "<mmultiscripts><mi>A</mi><mi>x</mi><none></none><mprescripts></mprescripts><mi>n</mi><none></none></mmultiscripts>",
        )
        assertTrue(b.glyph("n").right <= b.glyph("A").x + 0.01f)
        assertTrue(b.glyph("x").x >= b.glyph("A").right - 0.01f)
    }

    // --- Radicals and delimiters ----------------------------------------------------------

    @Test
    fun squareRootCoversItsContent() {
        val b = layout("<msqrt><mi>x</mi><mo>+</mo><mn>1</mn></msqrt>")
        val x = b.glyph("x")
        val one = b.glyph("1")
        val bar = b.rules().single()
        val sign = b.strokes().single()
        assertTrue(bar.top + bar.height <= x.top, "the bar clears the content")
        assertTrue(bar.x <= x.x && bar.x + bar.width >= one.right, "the bar spans the content")
        assertTrue(sign.maxY >= x.bottom, "the sign reaches below the content")
        assertTrue(sign.maxX <= x.x, "the sign stays left of the content")
    }

    @Test
    fun rootIndexSitsInTheCrook() {
        val b = layout("<mroot><mi>x</mi><mn>3</mn></mroot>")
        val three = b.glyph("3")
        assertEquals(50f, three.size, 0.01f, "the index is two script sizes down")
        assertTrue(three.right <= b.glyph("x").x)
        assertTrue(three.baseline < b.glyph("x").baseline)
    }

    @Test
    fun matrixBracketsSpanTheRows() {
        val b = layout(
            "<mrow><mo>(</mo><mtable><mtr><mtd><mn>1</mn></mtd><mtd><mn>10</mn></mtd></mtr>" +
                "<mtr><mtd><mn>0</mn></mtd><mtd><mn>1</mn></mtd></mtr></mtable><mo>)</mo></mrow>",
            display = true,
        )
        val parens = b.strokes()
        assertEquals(2, parens.size, "both parentheses are drawn to height")
        val cells = b.ops.filterIsInstance<MathOp.Glyph>()
        for (p in parens) {
            assertTrue(p.minY <= cells.minOf { it.top } && p.maxY >= cells.maxOf { it.bottom })
        }
        assertTrue(parens[0].maxX <= cells.minOf { it.x } && parens[1].minX >= cells.maxOf { it.right })
        val ten = b.glyph("10")
        val lowerRight = b.glyphs("1").maxBy { it.x }
        assertEquals(ten.x + ten.size / 2f, lowerRight.x + lowerRight.size / 4f, 0.5f, "columns are centered")
        assertTrue(b.glyph("0").top >= b.glyphs("1").minBy { it.x }.bottom, "rows are stacked")
    }

    @Test
    fun casesAlignLeftUnderOneBrace() {
        val l = "class=\"mwe-math-columnalign-l\""
        val b = layout(
            "<mrow><mo>{</mo><mtable><mtr><mtd $l><mi>x</mi></mtd><mtd $l><mtext>if positive</mtext></mtd></mtr>" +
                "<mtr><mtd $l><mo>−</mo><mi>x</mi></mtd><mtd $l><mtext>else</mtext></mtd></mtr></mtable>" +
                "<mo data-mjx-texclass=\"CLOSE\"></mo></mrow>",
            display = true,
        )
        assertEquals(1, b.strokes().size, "one brace, no closing fence")
        assertEquals(b.glyph("if positive").x, b.glyph("else").x, 0.01f)
        assertEquals(b.glyphs("x").minBy { it.baseline }.x, b.glyph("−").x, 0.01f)
    }

    @Test
    fun alignedSystemsMeetAtTheRelation() {
        val r = "class=\"mwe-math-columnalign-r\""
        val l = "class=\"mwe-math-columnalign-l\""
        val b = layout(
            "<mtable displaystyle=\"true\" class=\"mwe-math-columnspacing-0em-2em\">" +
                "<mtr><mtd $r><mn>2</mn><mi>x</mi></mtd><mtd $l><mi></mi><mo>=</mo><mn>4</mn></mtd></mtr>" +
                "<mtr><mtd $r><mi>y</mi></mtd><mtd $l><mi></mi><mo>=</mo><mn>10</mn></mtd></mtr></mtable>",
            display = true,
        )
        assertEquals(b.glyph("x").right, b.glyph("y").right, 0.01f, "the left column is flush right")
        val eq = b.glyphs("=")
        assertEquals(eq[0].x, eq[1].x, 0.01f, "the relations line up")
        assertTrue(eq[0].x >= b.glyph("x").right, "no column gap before the relation")
    }

    @Test
    fun stretchyFalseParenStaysAGlyph() {
        val b = layout("<mo stretchy=\"false\">(</mo><mfrac><mi>a</mi><mi>b</mi></mfrac><mo stretchy=\"false\">)</mo>")
        assertTrue(b.strokes().isEmpty())
        assertEquals(1, b.glyphs("(").size)
    }

    @Test
    fun bigDelimiterTakesItsSetSize() {
        val b = layout("<mo minsize=\"2.047em\" maxsize=\"2.047em\">(</mo><mi>x</mi>")
        val p = b.strokes().single()
        assertEquals(204.7f, p.maxY - p.minY, 0.5f)
    }

    // --- Accents ---------------------------------------------------------------------------

    @Test
    fun hatOnALetterIsAGlyph() {
        val b = layout("<mover><mi>x</mi><mo stretchy=\"true\">^</mo></mover>")
        assertTrue(b.strokes().isEmpty())
        assertTrue(b.glyph("ˆ").bottom <= b.glyph("x").top)
    }

    @Test
    fun wideHatStretchesOverItsBase() {
        val b = layout("<mover><mrow><mi>x</mi><mi>y</mi><mi>z</mi></mrow><mo stretchy=\"true\">^</mo></mover>")
        val hat = b.strokes().single()
        assertEquals(b.glyph("x").x, hat.minX, 0.01f)
        assertEquals(b.glyph("z").right, hat.maxX, 0.01f)
        assertTrue(hat.maxY < b.glyph("x").top)
    }

    @Test
    fun overlineIsARule() {
        val b = layout("<mover><mi>x</mi><mo>‾</mo></mover>")
        val bar = b.rules().single()
        assertEquals(50f, bar.width, 0.01f)
        assertTrue(bar.top + bar.height < b.glyph("x").top)
    }

    @Test
    fun underbraceCarriesItsLabelBelow() {
        val b = layout(
            "<munder><munder><mrow><mi>a</mi><mo>+</mo><mi>b</mi></mrow><mo>⏟</mo></munder><mtext>sum</mtext></munder>",
            display = true,
        )
        val brace = b.strokes().single()
        assertTrue(brace.minY >= b.glyph("a").bottom)
        assertTrue(b.glyph("sum").top >= brace.maxY)
        assertEquals(71f, b.glyph("sum").size, 0.01f)
    }

    @Test
    fun labelledArrowStretchesToItsLabel() {
        val b = layout("<mover><mo>→</mo><mtext>heat and pressure</mtext></mover>")
        val shaft = b.strokes().maxBy { it.maxX - it.minX }
        val label = b.glyph("heat and pressure")
        assertTrue(shaft.maxX - shaft.minX >= label.right - label.x)
    }

    // --- Spacing ----------------------------------------------------------------------------

    @Test
    fun relationsGetThickSpaceAndUnaryMinusNone() {
        val eq = layout("<mi>a</mi><mo>=</mo><mi>b</mi>")
        assertEquals(50f + 500f / 18f, eq.glyph("=").x, 0.01f)
        val neg = layout("<mo>−</mo><mi>x</mi>")
        assertEquals(50f, neg.glyph("x").x, 0.01f, "a leading minus is unary")
        val bin = layout("<mi>a</mi><mo>−</mo><mi>b</mi>")
        assertEquals(50f + 400f / 18f, bin.glyph("−").x, 0.01f)
    }

    @Test
    fun scriptsDropTheWideSpaces() {
        val b = layout("<msup><mi>e</mi><mrow><mi>a</mi><mo>=</mo><mi>b</mi></mrow></msup>")
        val a = b.glyph("a")
        assertEquals(a.right, b.glyph("=").x, 0.01f)
    }

    @Test
    fun negativeSpaceTightens() {
        val b = layout("<mi>a</mi><mspace width=\"-0.167em\"></mspace><mi>b</mi>")
        assertEquals(50f - 16.7f, b.glyph("b").x, 0.01f)
    }

    @Test
    fun phantomTakesRoomButDrawsNothing() {
        val b = layout("<mphantom><mi>x</mi></mphantom><mi>y</mi>")
        assertTrue(b.glyphs("x").isEmpty())
        assertEquals(50f, b.glyph("y").x, 0.01f)
    }

    @Test
    fun strutsSetHeightWithoutWidth() {
        val b = layout("<mpadded width=\"0\" height=\"8.6pt\" depth=\"3pt\"><mrow></mrow></mpadded><mi>x</mi>")
        assertEquals(86f, b.ascent, 0.01f)
        assertEquals(30f, b.descent, 0.01f)
        assertEquals(0f, b.glyph("x").x, 0.01f)
    }

    // --- Styles and alphabets ------------------------------------------------------------------

    @Test
    fun lettersAreItalicAndWordsUpright() {
        val b = layout("<mi>x</mi><mi>sin</mi><mi mathvariant=\"normal\">Γ</mi>")
        assertTrue(b.glyph("x").italic)
        assertFalse(b.glyph("sin").italic)
        assertFalse(b.glyph("Γ").italic)
    }

    @Test
    fun lettersAlreadyStyledByUnicodeAreNotSlantedAgain() {
        val b = layout("<mi>𝐅</mi><mi>ℝ</mi><mi>x</mi>")
        assertFalse(b.glyph("𝐅").italic, "a math-bold letter is upright bold by its code point")
        assertFalse(b.glyph("ℝ").italic)
        assertTrue(b.glyph("x").italic)
    }

    @Test
    fun doubleStruckUsesTheMathAlphabet() {
        assertEquals(1, layout("<mi mathvariant=\"double-struck\">R</mi>").glyphs("ℝ").size)
        assertEquals(1, layout("<mi mathvariant=\"double-struck\">A</mi>").glyphs("𝔸").size)
    }

    @Test
    fun undrawableMathLettersFallBackToStyledPlainOnes() {
        val noMathAlphabet = object : Fake() {
            override fun canDraw(text: String): Boolean = text.codePoints().noneMatch { it >= 0x1D400 }
        }
        val b = layout("<mi>𝐀</mi>", m = noMathAlphabet)
        val a = b.glyph("A")
        assertTrue(a.bold)
    }

    @Test
    fun colouredTermsAreMuted() {
        val b = layout("<mstyle mathcolor=\"#ED1B23\"><mi>a</mi></mstyle><mi>b</mi>")
        assertTrue(b.glyph("a").muted)
        assertFalse(b.glyph("b").muted)
    }

    @Test
    fun boxedContentGetsFourSides() {
        assertEquals(4, layout("<menclose notation=\"box\"><mi>x</mi></menclose>").rules().size)
    }

    // --- What it refuses ------------------------------------------------------------------------

    @Test
    fun unknownElementsAreNotGuessed() {
        for (src in listOf(
            "<mlongdiv><mn>3</mn><mn>12</mn></mlongdiv>",
            "<merror><mtext>Undefined control sequence</mtext></merror>",
            "<mi>a</mi><mspace linebreak=\"newline\"></mspace><mi>b</mi>",
            "<menclose notation=\"fancy\"><mi>x</mi></menclose>",
            "<mi>a</mi><mglyph src=\"x.png\"></mglyph>",
        )) {
            assertFalse(MathLayout.supports(math(src)), src)
            assertNull(MathLayout.layout(math(src), size, metrics), src)
        }
    }

    @Test
    fun displayScaleShrinksThenStops() {
        assertEquals(1f, MathLayout.displayScale(100f, 200f))
        assertEquals(0.8f, MathLayout.displayScale(100f, 80f), 0.0001f)
        assertEquals(0.7f, MathLayout.displayScale(100f, 50f), 0.0001f)
    }

    @Test
    fun flatFormulasStayOnTheLine() {
        for (src in listOf(
            "<msup><mi>x</mi><mn>2</mn></msup>",
            "<msub><mi>a</mi><mi>n</mi></msub><mo>+</mo><mn>1</mn>",
            "<mover><mi>x</mi><mo stretchy=\"true\">^</mo></mover>",
            "<mover><mrow><mi>A</mi><mi>B</mi></mrow><mo>‾</mo></mover>",
            "<munder><mo>lim</mo><mrow><mi>n</mi><mo>→</mo><mi>∞</mi></mrow></munder>",
        )) assertFalse(MathLayout.needs2D(math(src)), src)
        for (src in listOf(
            "<mfrac><mi>a</mi><mi>b</mi></mfrac>",
            "<msubsup><mi>x</mi><mi>i</mi><mn>2</mn></msubsup>",
            "<msup><mi>e</mi><msup><mi>x</mi><mn>2</mn></msup></msup>",
            "<msqrt><mi>x</mi></msqrt>",
            "<mo minsize=\"1.2em\">(</mo><mi>x</mi>",
            "<mover><mrow><mi>x</mi><mi>y</mi></mrow><mo>^</mo></mover>",
            "<mover><mi>x</mi><mo>⏞</mo></mover>",
            "<munderover><mo>∑</mo><mi>i</mi><mi>n</mi></munderover>",
        )) assertTrue(MathLayout.needs2D(math(src)), src)
    }

    // --- Every equation in the fixtures ---------------------------------------------------------

    @Test
    fun everyFixtureEquationLaysOut() {
        val dir = File(checkNotNull(javaClass.getResource("/fixtures/articles")).toURI())
        var count = 0
        val failed = ArrayList<String>()
        for (f in dir.listFiles().orEmpty().sortedBy { it.name }) {
            if (!f.name.endsWith(".html")) continue
            for (m in all(HtmlTree.parse(f.readText()), "math")) {
                count++
                val box = MathLayout.layout(m, size, metrics)
                if (box == null) {
                    failed.add(f.name)
                    continue
                }
                assertTrue(box.width.isFinite() && box.ascent.isFinite() && box.descent.isFinite(), f.name)
                for (op in box.ops) {
                    val finite = when (op) {
                        is MathOp.Glyph -> op.x.isFinite() && op.baseline.isFinite() && op.size > 0f
                        is MathOp.Rule -> op.x.isFinite() && op.top.isFinite() && op.width >= 0f && op.height >= 0f
                        is MathOp.Stroke -> op.points.all { it.isFinite() }
                    }
                    assertTrue(finite, "${f.name}: $op")
                }
            }
        }
        assertTrue(count > 1500, "fixtures hold $count equations")
        assertEquals(emptyList(), failed, "equations the layout refused")
    }

    // --- supports() answers for layout(): a formula extraction keeps must draw ---

    @Test
    fun malformedFractionsAndRootsAreNotSupported() {
        for (inner in listOf("<mfrac><mi>a</mi></mfrac>", "<mroot><mi>a</mi></mroot>", "<mfrac><mi>a</mi><mi>b</mi><mi>c</mi></mfrac>")) {
            val m = math(inner)
            assertNull(MathLayout.layout(m, size, metrics), inner)
            assertFalse(MathLayout.supports(m), "supports() must agree with layout(): $inner")
        }
    }

    @Test
    fun nestingDeeperThanTheLayoutGoesIsNotSupported() {
        val deep = math("<mrow>".repeat(80) + "<mi>x</mi>" + "</mrow>".repeat(80))
        assertNull(MathLayout.layout(deep, size, metrics))
        assertFalse(MathLayout.supports(deep), "supports() must agree with layout() on depth")
        val shallow = math("<mrow>".repeat(20) + "<mi>x</mi>" + "</mrow>".repeat(20))
        assertTrue(MathLayout.supports(shallow))
        assertNotNull(MathLayout.layout(shallow, size, metrics))
    }
}
