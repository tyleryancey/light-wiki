package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/** M3 end-to-end gate: real fixtures through pipeline + extraction yield sane documents. */
class FixtureExtractionTest {

    private fun extract(slug: String): ArticleDocument {
        val html = javaClass.getResourceAsStream("/fixtures/articles/$slug.html")
            ?.bufferedReader()?.readText() ?: fail("fixture missing: $slug.html")
        return ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(html)))
    }

    @Test
    fun `mercury element extracts a substantial document with infobox after lead`() {
        val doc = extract("mercury-element")
        assertTrue(doc.blocks.size > 50, "expected substantial block count, got ${doc.blocks.size}")
        val firstPara = doc.blocks.indexOfFirst { it is Block.Paragraph }
        val firstInfobox = doc.blocks.indexOfFirst { it is Block.InfoboxCard }
        assertTrue(firstPara >= 0, "has paragraphs")
        assertTrue(firstInfobox > firstPara, "infobox card after lead paragraph (reflow)")
        assertTrue(doc.blocks.any { it is Block.Heading && it.level == 2 }, "has h2 headings")
        assertTrue(doc.blocks.any { it is Block.Figure }, "has figures")
        val headingTexts = doc.blocks.filterIsInstance<Block.Heading>().map { it.text }
        for (dropped in listOf("References", "External links", "See also", "Further reading")) {
            assertTrue(headingTexts.none { it == dropped }, "appendix '$dropped' dropped")
        }
        val emptyParas = doc.blocks.count { it is Block.Paragraph && it.spans.isEmpty() }
        assertTrue(emptyParas == 0, "no empty paragraphs")
    }

    @Test
    fun `mercury-element yields no empty infobox card`() {
        val doc = extract("mercury-element")
        val cards = doc.blocks.filterIsInstance<Block.InfoboxCard>()
        assertTrue(cards.isNotEmpty(), "the element infobox must still extract")
        assertTrue(cards.none { it.rows.isEmpty() }, "no card may ship with zero rows")
        // A gate that only checks "nonempty, no zero-row cards" can't tell recovery
        // from disappearance: mercury-element's ib-element infobox already had rows
        // before this fix, so if the chembox card vanished entirely (null) instead
        // of recovering its rows, both assertions above would still pass. Pin the
        // recovery itself: both cards present, and the chembox's two-td rows intact.
        assertTrue(
            cards.size >= 2,
            "expected both the ib-element infobox and the recovered chembox card, got ${cards.size}",
        )
        val chembox = cards.firstOrNull { card -> card.rows.any { it.label == "Signal word" } }
            ?: fail("no card carries the recovered chembox rows (e.g. \"Signal word\")")
        assertTrue(
            chembox.rows.size >= 3,
            "expected the recovered chembox card to carry several two-td rows, got ${chembox.rows.size}",
        )
    }

    @Test
    fun `marie curie extracts an infobox card with rows`() {
        val doc = extract("marie-curie")
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().firstOrNull()
            ?: fail("no infobox card")
        assertTrue(card.rows.size >= 5, "expected several infobox rows, got ${card.rows.size}")
    }

    @Test
    fun `stub article extracts a non-empty document`() {
        val doc = extract("vestmanna")
        assertTrue(doc.blocks.isNotEmpty())
        assertTrue(doc.blocks.any { it is Block.Paragraph })
    }

    @Test
    fun `gettysburg address extracts blockquotes`() {
        val doc = extract("gettysburg-address")
        assertTrue(doc.blocks.any { it is Block.Blockquote }, "speech article yields blockquotes")
    }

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

    private fun bodyText(doc: ArticleDocument): String = doc.blocks.joinToString("\n") { block ->
        when (block) {
            is Block.Paragraph -> block.spans.joinToString("") { it.text }
            is Block.Equation -> block.spans.joinToString("") { it.text }
            is Block.ListBlock -> block.items.flatMap { it.spans }.joinToString("") { it.text }
            is Block.Blockquote -> block.spans.joinToString("") { it.text }
            is Block.Table -> block.rows.flatten().joinToString(" ") { it.text }
            is Block.InfoboxCard -> block.rows.joinToString(" ") { it.label + " " + it.value }
            else -> ""
        }
    }

    @Test
    fun `fourier transform draws every display equation`() {
        val doc = extract("fourier-transform")
        val drawn = doc.blocks.count { it is Block.Equation }
        val noted = doc.blocks.count { it == Block.Notice(Strings.EN.equationNotShown) }
        assertTrue(drawn > 50, "display equations must become Equation blocks, got $drawn")
        assertEquals(0, noted, "matrices, cases and aligned systems are drawn too")
        assertFalse("displaystyle" in bodyText(doc), "no TeX source anywhere on the page")
    }

    @Test
    fun `great wave shows every picture of its multiple-image boxes`() {
        val captions = extract("great-wave-kanagawa").blocks.filterIsInstance<Block.Figure>().mapNotNull { it.caption }
        for (start in listOf("Fractal-like detail", "Detail of the small wave", "Kanagawa-oki Honmoku no zu", "Oshiokuri Hato Tsusen no Zu", "Kaijo no Fuji")) {
            assertTrue(captions.any { it.startsWith(start) }, "missing picture: $start")
        }
    }

    @Test
    fun `mercury's silver-mine map keeps all eleven pins`() {
        val map = extract("mercury-element").blocks.filterIsInstance<Block.Figure>()
            .single { it.caption?.startsWith("The location of major 18th century Spanish silver") == true }
        assertEquals(11, map.markers.size)
        assertTrue("Idrija" in map.caption.orEmpty())
    }

    @Test
    fun `fourier transform keeps its equation numbers in order`() {
        val labels = extract("fourier-transform").blocks.filterIsInstance<Block.Equation>().mapNotNull { it.label }
        assertEquals(listOf("(Eq.1)", "(Eq.2)"), labels.take(2))
    }

    @Test
    fun `math fixtures leave no equation unshown`() {
        for (slug in listOf(
            "matrix-mathematics", "absolute-value", "system-of-linear-equations", "stokes-theorem", "actuarial-notation",
            "quadratic-formula",
        )) {
            val doc = extract(slug)
            assertEquals(0, doc.blocks.count { it == Block.Notice(Strings.EN.equationNotShown) }, slug)
            val inlineNotes = doc.blocks.filterIsInstance<Block.Paragraph>()
                .sumOf { p -> p.spans.count { it.text == Strings.EN.inlineEquationNotShown } }
            assertEquals(0, inlineNotes, slug)
            assertTrue(doc.blocks.filterIsInstance<Block.Paragraph>().any { p -> p.spans.any { it.math } }, slug)
        }
    }

    @Test
    fun `the quadratic formula article opens its first display equation correctly`() {
        val doc = extract("quadratic-formula")
        val first = doc.blocks.filterIsInstance<Block.Equation>().first()
        assertEquals("x = (−b ± √(b^{2} − 4ac))/(2a),", markup(first.spans))
    }

    @Test
    fun `population list extracts a table with many rows`() {
        val doc = extract("list-countries-population-un")
        val table = doc.blocks.filterIsInstance<Block.Table>().maxByOrNull { it.rows.size }
            ?: fail("no table extracted")
        assertTrue(table.rows.size > 100, "expected many rows, got ${table.rows.size}")
    }

    @Test
    fun `presidents list keeps row spans and shades party colors`() {
        val doc = extract("list-presidents-us")
        val cells = doc.blocks.filterIsInstance<Block.Table>().flatMap { it.rows.flatten() }
        assertTrue(cells.count { it.rowSpan > 1 } > 50, "terms span rows")
        assertTrue(cells.count { it.shade != null } > 20, "party color cells become gray shades")
    }

    @Test
    fun `numblk equation boxes yield math and never become a table`() {
        val doc = extract("fourier-transform")
        val eqChromeCell = Regex("""\(?Eq\.\d+\)?""")
        val leaked = doc.blocks.filterIsInstance<Block.Table>()
            .flatMap { it.rows }.flatten()
            .filter { eqChromeCell.matches(it.text.trim()) }
        assertEquals(emptyList(), leaked, "equation-box chrome must not survive as a table cell")
    }

    @Test
    fun `fur elise offers its recordings as audio`() {
        val doc = extract("fur-elise")
        val audio = doc.blocks.filterIsInstance<Block.Audio>()
        assertTrue(audio.isNotEmpty(), "the article's recordings must survive")
        assertTrue(audio.all { it.src.startsWith("https://upload.wikimedia.org/") }, "every clip comes from Commons")
    }

    @Test
    fun `golden gate bridge keeps its map, its video still and its galleries`() {
        val doc = extract("golden-gate-bridge")
        assertTrue(doc.figures.any { it.kind == FigureKind.MAP }, "the Kartographer map is a figure")
        assertTrue(doc.figures.any { it.kind == FigureKind.VIDEO_STILL }, "videos show as stills")
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().first()
        assertTrue(card.entries.any { it is InfoboxEntry.Media }, "the infobox photograph survives")
        assertTrue(doc.figures.size > 10, "gallery images stack as figures, got ${doc.figures.size}")
    }

    @Test
    fun `marie curie infobox lists keep one item per line`() {
        val doc = extract("marie-curie")
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().first()
        assertTrue(card.rows.any { '\n' in it.value }, "plainlist values break per item")
        assertTrue(card.rows.none { "\n\n" in it.value || it.value.startsWith("\n") }, "no blank or leading lines")
    }

    @Test
    fun `not-to-be-confused notes survive on the fixtures that carry them`() {
        val doc = extract("vestmanna")
        val notes = doc.blocks.filterIsInstance<Block.Hatnote>().map { n -> n.spans.joinToString("") { it.text } }
        assertTrue(notes.any { it.startsWith("Not to be confused") }, "got $notes")
    }

    @Test
    fun `benjamin tucker drops its citations-and-notes apparatus`() {
        val doc = extract("benjamin-tucker")
        val headings = doc.blocks.filterIsInstance<Block.Heading>().map { it.text }
        assertFalse(headings.any { it.startsWith("Citations and notes") }, "got $headings")
    }

    @Test
    fun `no fixture leaks a citation backlink caret`() {
        val doc = extract("great-wave-kanagawa")
        val listText = doc.blocks.filterIsInstance<Block.ListBlock>()
            .flatMap { it.items }.joinToString("\n") { item -> item.spans.joinToString("") { it.text } }
        assertFalse(listText.lines().any { it.trimStart().startsWith("^") }, "a note must not start with ^")
    }

    @Test
    fun `every fixture extracts without leaking TeX`() {
        val slugs = listOf(
            "benjamin-tucker", "caffeine", "fourier-transform", "fur-elise", "gettysburg-address",
            "golden-gate-bridge", "great-wave-kanagawa", "list-countries-population-un", "list-presidents-us",
            "marie-curie", "mary-anning", "mercury-disambiguation", "mercury-element", "outline-of-chemistry",
            "quadratic-formula", "vestmanna",
        )
        for (slug in slugs) {
            val text = bodyText(extract(slug))
            assertFalse("\\displaystyle" in text || "\\frac" in text, "$slug leaks TeX")
        }
    }

    @Test
    fun `great-wave drops its citation apparatus`() {
        val doc = extract("great-wave-kanagawa")
        val headings = doc.blocks.filterIsInstance<Block.Heading>().map { it.text }
        assertFalse(headings.any { it.startsWith("Citations") }, "Citations must drop")
        assertFalse(headings.any { it.startsWith("General and cited sources") }, "sources must drop")
        assertTrue(headings.any { it.startsWith("Explanatory notes") }, "explanatory notes are content")

        // The heading surviving is not enough on its own — pin the body under
        // it too, so a change that keeps the heading but drops the list (e.g.
        // an over-eager clutter class) still fails. The notes render as
        // ol.references; the ^ backlink is clutter and drops.
        val notesIndex = doc.blocks.indexOfFirst { it is Block.Heading && it.text.startsWith("Explanatory notes") }
        val notesList = doc.blocks.drop(notesIndex + 1)
            .takeWhile { it !is Block.Heading }
            .filterIsInstance<Block.ListBlock>()
            .firstOrNull()
        assertTrue(notesList != null, "Explanatory notes heading must be followed by its list body")
        val notesText = notesList.items.joinToString(" ") { item -> item.spans.joinToString("") { it.text } }
        assertTrue("Also known as" in notesText, "the first explanatory note's body must survive extraction")
    }
}
