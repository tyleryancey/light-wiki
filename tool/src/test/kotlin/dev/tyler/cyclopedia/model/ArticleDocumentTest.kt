package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.parser.HtmlNodes
import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Model-extraction tests per block type (M3). Input is pipeline-cleaned HTML, as in production. */
class ArticleDocumentTest {

    private fun extract(html: String): ArticleDocument =
        ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(html)))

    // --- Paragraphs & spans ---

    @Test
    fun `paragraph extracts bold and italic spans in order`() {
        val doc = extract("<p>Plain <b>bold</b> and <i>italic</i> and <b><i>both</i></b>.</p>")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals(
            listOf(
                InlineSpan("Plain "),
                InlineSpan("bold", bold = true),
                InlineSpan(" and "),
                InlineSpan("italic", italic = true),
                InlineSpan(" and "),
                InlineSpan("both", bold = true, italic = true),
                InlineSpan("."),
            ),
            para.spans,
        )
    }

    @Test
    fun `strong and em map to bold and italic`() {
        val doc = extract("<p><strong>S</strong><em>E</em></p>")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals(listOf(InlineSpan("S", bold = true), InlineSpan("E", italic = true)), para.spans)
    }

    @Test
    fun `blank paragraphs are dropped`() {
        val doc = extract("<p>  </p><p>real</p><p class=\"mw-empty-elt\"></p>")
        assertEquals(1, doc.blocks.size)
        assertEquals(listOf(InlineSpan("real")), (doc.blocks[0] as Block.Paragraph).spans)
    }

    @Test
    fun `whitespace runs collapse within spans`() {
        val doc = extract("<p>a\n  b\t c</p>")
        assertEquals(listOf(InlineSpan("a b c")), (doc.blocks.single() as Block.Paragraph).spans)
    }

    // --- Headings ---

    @Test
    fun `headings h2 to h6 extract with level`() {
        val doc = extract("<h2>Two</h2><h3>Three</h3><h4>Four</h4><h5>Five</h5><h6>Six</h6><p>x</p>")
        val headings = doc.blocks.filterIsInstance<Block.Heading>()
        assertEquals(
            listOf(2 to "Two", 3 to "Three", 4 to "Four", 5 to "Five", 6 to "Six"),
            headings.map { it.level to it.text },
        )
    }

    @Test
    fun `wrapped mw-heading divs extract their heading`() {
        val doc = extract("""<div class="mw-heading mw-heading2"><h2 id="History">History</h2></div><p>body</p>""")
        assertEquals(Block.Heading(2, "History"), doc.blocks.first())
    }

    @Test
    fun `wrapped level-five headings extract too`() {
        val doc = extract("""<div class="mw-heading mw-heading5"><h5 id="Early">Early</h5></div><p>body</p>""")
        assertEquals(Block.Heading(5, "Early"), doc.blocks.first())
    }

    // --- Lists ---

    @Test
    fun `unordered and ordered lists extract with flag`() {
        val doc = extract("<ul><li>a</li><li>b</li></ul><ol><li>one</li></ol>")
        val (ul, ol) = doc.blocks.map { it as Block.ListBlock }
        assertEquals(false, ul.ordered)
        assertEquals(listOf("a", "b"), ul.items.map { it.spans.single().text })
        assertEquals(true, ol.ordered)
        assertEquals(listOf("one"), ol.items.map { it.spans.single().text })
    }

    @Test
    fun `lists nest to any depth`() {
        val doc = extract(
            """
            <ul>
              <li>top
                <ul>
                  <li>second
                    <ul><li>third-a</li><li>third-b<ul><li>fourth</li></ul></li></ul>
                  </li>
                </ul>
              </li>
            </ul>
            """.trimIndent(),
        )
        val top = (doc.blocks.single() as Block.ListBlock).items.single()
        assertEquals("top", top.spans.single().text)
        val second = top.children.single()
        assertEquals("second", second.spans.single().text)
        assertEquals(listOf("third-a", "third-b"), second.children.map { it.spans.single().text })
        assertEquals(listOf("fourth"), second.children[1].children.map { it.spans.single().text })
    }

    @Test
    fun `nested lists keep document order across siblings`() {
        val doc = extract(
            """
            <ul><li>top<ul>
              <li>A<ul><li>A1</li><li>A2</li></ul></li>
              <li>B<ul><li>B1</li></ul></li>
            </ul></li></ul>
            """.trimIndent(),
        )
        val top = (doc.blocks.single() as Block.ListBlock).items.single()
        assertEquals(listOf("A", "B"), top.children.map { it.spans.single().text })
        assertEquals(listOf("A1", "A2"), top.children[0].children.map { it.spans.single().text })
        assertEquals(listOf("B1"), top.children[1].children.map { it.spans.single().text })
    }

    @Test
    fun `a nested ordered list is marked ordered`() {
        val doc = extract("<ul><li>steps<ol><li>first</li><li>second</li></ol></li><li>plain<ul><li>x</li></ul></li></ul>")
        val (steps, plain) = (doc.blocks.single() as Block.ListBlock).items
        assertTrue(steps.childrenOrdered, "children from an <ol> are numbered")
        assertFalse(plain.childrenOrdered, "children from a <ul> are bulleted")
    }

    @Test
    fun `whitespace at style boundaries collapses to a single space`() {
        // M3-review finding 5: no double space across a style change.
        val doc = extract("<p>foo\n<b>\nbar</b></p>")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals(listOf(InlineSpan("foo "), InlineSpan("bar", bold = true)), para.spans)
    }

    // --- Super- and subscripts ---

    @Test
    fun `sup and sub keep their baseline in paragraphs`() {
        val doc = extract("<p>E = mc<sup>2</sup> and H<sub>2</sub>O</p>")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals(
            listOf(
                InlineSpan("E = mc"),
                InlineSpan("2", script = Script.SUPER),
                InlineSpan(" and H"),
                InlineSpan("2", script = Script.SUB),
                InlineSpan("O"),
            ),
            para.spans,
        )
    }

    @Test
    fun `plain-text cells spell scripts with Unicode where they can`() {
        val doc = extract(
            "<table><tr><td>km<sup>2</sup></td><td>CO<sub>2</sub></td><td>1<sup>st</sup></td><td>e<sup>iπ</sup></td><td>10<sup>−3</sup></td></tr></table>",
        )
        val table = doc.blocks.single() as Block.Table
        assertEquals(listOf("km²", "CO₂", "1st", "e^(iπ)", "10⁻³"), table.rows.single().map { it.text })
    }

    // --- Blockquote ---

    @Test
    fun `blockquote extracts spans`() {
        val doc = extract("<blockquote><p>Four score and <i>seven</i> years</p></blockquote>")
        val quote = doc.blocks.single() as Block.Blockquote
        assertEquals(listOf(InlineSpan("Four score and "), InlineSpan("seven", italic = true), InlineSpan(" years")), quote.spans)
    }

    // --- Figures ---

    @Test
    fun `figure extracts src, dimensions, caption`() {
        val doc = extract(
            """<figure typeof="mw:File/Thumb"><img src="https://upload.wikimedia.org/x.jpg" width="220" height="140"><figcaption>A caption</figcaption></figure>""",
        )
        assertEquals(Block.Figure("https://upload.wikimedia.org/x.jpg", 220, 140, "A caption"), doc.blocks.single())
    }

    @Test
    fun `figure without caption has null caption and survives`() {
        val doc = extract("""<figure><img src="https://u.org/y.png" width="10" height="20"></figure>""")
        assertEquals(Block.Figure("https://u.org/y.png", 10, 20, null), doc.blocks.single())
    }

    @Test
    fun `figure without media leaves a note, not an orphan caption`() {
        val doc = extract("<figure><figcaption>orphan</figcaption></figure><p>x</p>")
        assertEquals(listOf("Omission", "Paragraph"), doc.blocks.map { it::class.simpleName })
        assertFalse("orphan" in allText(doc))
    }

    // --- Infobox ---

    @Test
    fun `infobox becomes key-value card after lead paragraph`() {
        val doc = extract(
            """
            <div class="mw-parser-output">
            <table class="infobox"><caption>Marie Curie</caption><tbody>
              <tr><th>Born</th><td>7 November 1867</td></tr>
              <tr><th>Fields</th><td>Physics, chemistry</td></tr>
              <tr><td colspan="2">decorative row</td></tr>
            </tbody></table>
            <p>Marie Curie was a physicist.</p>
            </div>
            """.trimIndent(),
        )
        assertEquals(2, doc.blocks.size)
        assertTrue(doc.blocks[0] is Block.Paragraph, "lead paragraph first (reflow)")
        val card = doc.blocks[1] as Block.InfoboxCard
        assertEquals("Marie Curie", card.title)
        assertEquals(
            listOf(InfoboxRow("Born", "7 November 1867"), InfoboxRow("Fields", "Physics, chemistry")),
            card.rows,
        )
    }

    @Test
    fun `an infobox whose rows cannot be read emits no card at all`() {
        val html = """
            <div class="mw-parser-output">
              <table class="infobox"><caption>Mercury</caption>
                <tr><th colspan="2">A banner with no value cell</th></tr>
              </table>
            </div>
        """.trimIndent()
        val doc = ArticleDocument.from(HtmlTree.parse(html))
        assertTrue(
            doc.blocks.none { it is Block.InfoboxCard },
            "a card with no readable rows is chrome with no content — emit nothing",
        )
    }

    @Test
    fun `a table whose labels are plain td cells still yields rows`() {
        // enwiki's own chembox spells label/value as two <td>s, not <th>+<td>.
        val html = """
            <div class="mw-parser-output">
              <table class="infobox"><caption>Mercury</caption>
                <tr><td>Signal word</td><td>Danger</td></tr>
                <tr><td>NFPA 704</td><td>2-0-0</td></tr>
              </table>
            </div>
        """.trimIndent()
        val doc = ArticleDocument.from(HtmlTree.parse(html))
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().single()
        assertEquals(2, card.rows.size, "both two-td rows must be read as label/value")
        assertEquals("Signal word", card.rows[0].label, "first cell is the label")
    }

    @Test
    fun `a two-cell data row in a table that has header rows is not misread`() {
        // The fallback is per TABLE, not per row: a table that uses <th> for its
        // labels is telling you where its labels are, so a two-cell row inside it
        // is something else — a data row — and must not become a label/value pair.
        val html = """
            <div class="mw-parser-output">
              <table class="infobox">
                <tr><th>Density</th><td>13.5 g/cm3</td></tr>
                <tr><td>1st: 10.4 eV</td><td>2nd: 18.7 eV</td></tr>
              </table>
            </div>
        """.trimIndent()
        val doc = ArticleDocument.from(HtmlTree.parse(html))
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().single()
        assertEquals(1, card.rows.size, "only the th+td row is a label/value pair")
        assertEquals("Density", card.rows[0].label, "the ionization data row must not become a row")
    }

    @Test
    fun `infobox list values keep one line per item, horizontal lists a middle dot`() {
        val doc = extract(
            """
            <table class="infobox"><tbody>
              <tr><th>Spouses</th><td><div class="plainlist"><ul><li>Ann</li><li>Bea</li></ul></div></td></tr>
              <tr><th>Genres</th><td><div class="hlist"><ul><li>Rock</li><li>Pop</li><li>Jazz</li></ul></div></td></tr>
              <tr><th>Born</th><td>1 May 1900<br>Paris, France</td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().single()
        assertEquals(
            listOf("Ann\nBea", "Rock · Pop · Jazz", "1 May 1900\nParis, France"),
            card.rows.map { it.value },
        )
    }

    @Test
    fun `infobox keeps its title row, image, section headers and rows in order`() {
        val doc = extract(
            """
            <table class="infobox"><tbody>
              <tr><th class="infobox-above" colspan="2">Golden Gate Bridge</th></tr>
              <tr><td class="infobox-image" colspan="2"><span><img src="https://upload.wikimedia.org/a.jpg" width="250" height="180"></span><div class="infobox-caption">The bridge at dusk</div></td></tr>
              <tr><th class="infobox-header" colspan="2">Characteristics</th></tr>
              <tr><th>Length</th><td>2,737 m</td></tr>
              <tr><td colspan="2"><img src="https://upload.wikimedia.org/flag.png" width="23" height="15"></td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().single()
        assertEquals("Golden Gate Bridge", card.title)
        assertEquals(
            listOf(
                InfoboxEntry.Media(Block.Figure("https://upload.wikimedia.org/a.jpg", 250, 180, "The bridge at dusk")),
                InfoboxEntry.Header("Characteristics"),
                InfoboxEntry.Row("Length", "2,737 m"),
            ),
            card.entries,
            "the flag is too small to be a picture",
        )
    }

    @Test
    fun `a locator map keeps its pin position`() {
        val doc = extract(
            """
            <table class="infobox"><tbody>
              <tr><th>Country</th><td>France</td></tr>
              <tr><td colspan="2"><div class="locmap"><div style="position:relative"><span><img src="https://upload.wikimedia.org/map.png" width="250" height="200"></span><div class="od" style="top:40%;left:25%"><span><img src="https://upload.wikimedia.org/pin.png" width="8" height="8"></span></div></div></div></td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val media = doc.blocks.filterIsInstance<Block.InfoboxCard>().single().entries.filterIsInstance<InfoboxEntry.Media>().single()
        assertEquals("https://upload.wikimedia.org/map.png", media.figure.src, "the pin is not the picture")
        assertEquals(listOf(Marker(0.25f, 0.4f)), media.figure.markers)
    }

    @Test
    fun `a Kartographer map in an infobox is a map figure`() {
        val src = "https://maps.wikimedia.org/img/osm-intl,13,37.8,-122.4,250x250.png?lang=en&domain=en.wikipedia.org&groups=_abc"
        val doc = extract(
            """
            <table class="infobox"><tbody>
              <tr><th>Location</th><td>San Francisco</td></tr>
              <tr><td class="infobox-full-data" colspan="2"><a class="mw-kartographer-map" href="/wiki/Special:Map"><img src="$src" width="250" height="250"></a><div class="infobox-caption">Interactive map of the Golden Gate</div></td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val figure = doc.figures.single()
        assertEquals(FigureKind.MAP, figure.kind)
        assertEquals("Map of the Golden Gate", figure.caption, "a still map is not interactive")
        assertEquals(src, figure.src, "the map's own query parameters are not tracking and must survive")
    }

    @Test
    fun `an infobox row whose value is only an image becomes a picture`() {
        val doc = extract(
            """
            <table class="infobox"><tbody>
              <tr><th>Born</th><td>1867</td></tr>
              <tr><th>Signature</th><td><img src="https://upload.wikimedia.org/sig.png" width="128" height="40"></td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val card = doc.blocks.filterIsInstance<Block.InfoboxCard>().single()
        assertEquals("https://upload.wikimedia.org/sig.png", card.entries.filterIsInstance<InfoboxEntry.Media>().single().figure.src)
    }

    // --- Hatnotes, galleries, media ---

    @Test
    fun `every hatnote survives, its article links as links`() {
        val doc = extract(
            """
            <div role="note" class="hatnote navigation-not-searchable">Not to be confused with <a href="/wiki/Mercury_(planet)">Mercury (planet)</a>.</div>
            <div role="note" class="hatnote navigation-not-searchable">Main article: <a href="/wiki/X">History of mercury</a></div>
            <p>Body.</p>
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                Block.Hatnote(
                    listOf(
                        InlineSpan("Not to be confused with "),
                        InlineSpan("Mercury (planet)", link = "Mercury (planet)"),
                        InlineSpan("."),
                    ),
                ),
                Block.Hatnote(listOf(InlineSpan("Main article: "), InlineSpan("History of mercury", link = "X"))),
                Block.Paragraph(listOf(InlineSpan("Body."))),
            ),
            doc.blocks,
        )
    }

    @Test
    fun `a gallery becomes a vertical stack of figures with captions`() {
        val doc = extract(
            """
            <ul class="gallery mw-gallery-traditional">
              <li class="gallerybox" style="width: 155px"><div class="thumb" style="width: 150px;"><span typeof="mw:File"><a href="/wiki/File:G1.jpg"><img src="https://upload.wikimedia.org/g1.jpg" width="120" height="90"></a></span></div><div class="gallerytext">One</div></li>
              <li class="gallerybox" style="width: 155px"><div class="thumb" style="width: 150px;"><span typeof="mw:File"><img src="https://upload.wikimedia.org/g2.jpg" width="120" height="80"></span></div><div class="gallerytext">Two</div></li>
            </ul>
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                Block.Figure("https://upload.wikimedia.org/g1.jpg", 120, 90, "One"),
                Block.Figure("https://upload.wikimedia.org/g2.jpg", 120, 80, "Two"),
            ),
            doc.blocks,
        )
    }

    @Test
    fun `audio prefers the mp3 transcode and keeps title, caption and duration`() {
        val doc = extract(
            """
            <figure typeof="mw:File"><span><audio controls="" preload="none" data-mwtitle="Fur_Elise.ogg" data-durationhint="175.5">
              <source src="https://upload.wikimedia.org/wikipedia/commons/x/Fur_Elise.ogg" type="audio/ogg; codecs=&quot;vorbis&quot;">
              <source src="https://upload.wikimedia.org/wikipedia/commons/transcoded/x/Fur_Elise.ogg.mp3" type="audio/mpeg">
            </audio></span><figcaption>Für Elise, performed on piano</figcaption></figure>
            """.trimIndent(),
        )
        assertEquals(
            Block.Audio(
                src = "https://upload.wikimedia.org/wikipedia/commons/transcoded/x/Fur_Elise.ogg.mp3",
                title = "Fur Elise",
                caption = "Für Elise, performed on piano",
                durationSeconds = 176,
            ),
            doc.blocks.single(),
        )
    }

    @Test
    fun `a video shows as its poster still`() {
        val doc = extract(
            """<figure typeof="mw:File/Thumb"><span><video poster="//upload.wikimedia.org/p.jpg?utm_source=x" width="220" height="124"><source src="https://upload.wikimedia.org/v.webm" type="video/webm"></video></span><figcaption>Launch</figcaption></figure>""",
        )
        assertEquals(
            Block.Figure("https://upload.wikimedia.org/p.jpg", 220, 124, "Launch", FigureKind.VIDEO_STILL),
            doc.blocks.single(),
        )
    }

    @Test
    fun `the figures list runs in reading order through infobox and body`() {
        val doc = extract(
            """
            <div class="mw-parser-output">
            <table class="infobox"><tbody><tr><td colspan="2"><img src="https://upload.wikimedia.org/lead.jpg" width="250" height="250"></td></tr><tr><th>A</th><td>b</td></tr></tbody></table>
            <p>Lead.</p>
            <figure><img src="https://upload.wikimedia.org/body.jpg" width="220" height="140"></figure>
            </div>
            """.trimIndent(),
        )
        assertEquals(
            listOf("https://upload.wikimedia.org/lead.jpg", "https://upload.wikimedia.org/body.jpg"),
            doc.figures.map { it.src },
        )
    }

    @Test
    fun `a term in a definition list is a bold line and its definition a paragraph`() {
        val doc = extract("<dl><dt>Term</dt><dd>What it means.</dd></dl>")
        assertEquals(
            listOf(Block.Paragraph(listOf(InlineSpan("Term", bold = true))), Block.Paragraph(listOf(InlineSpan("What it means.")))),
            doc.blocks,
        )
    }

    // --- Tables ---

    @Test
    fun `a table keeps header cells, rows and source order`() {
        val doc = extract(
            """
            <table class="wikitable"><tbody>
              <tr><th>Name</th><th>Value</th></tr>
              <tr><td>a</td><td>1</td></tr>
              <tr><td>b</td><td>2</td></tr>
            </tbody></table>
            """.trimIndent(),
        )
        val table = doc.blocks.single() as Block.Table
        assertEquals(
            listOf(
                listOf(TableCell("Name", header = true), TableCell("Value", header = true)),
                listOf(TableCell("a"), TableCell("1")),
                listOf(TableCell("b"), TableCell("2")),
            ),
            table.rows,
        )
    }

    @Test
    fun `table cells keep their row and column spans`() {
        val doc = extract(
            """<table><tr><th colspan="2">Head</th></tr><tr><td rowspan=" 2 ">a</td><td>1</td></tr><tr><td>2</td></tr><tr><td colspan="0">z</td></tr></table>""",
        )
        val table = doc.blocks.single() as Block.Table
        assertEquals(
            listOf(
                listOf(TableCell("Head", header = true, colSpan = 2)),
                listOf(TableCell("a", rowSpan = 2), TableCell("1")),
                listOf(TableCell("2")),
                listOf(TableCell("z")),
            ),
            table.rows,
            "a zero or malformed span counts as one",
        )
    }

    @Test
    fun `colored cells carry a gray shade, white and unstyled cells none`() {
        val doc = extract(
            """<table><tr><td style="background:#f88">red</td><td style="background-color: #ffffff">white</td><td bgcolor="#228B22">green</td><td>plain</td></tr></table>""",
        )
        val (red, white, green, plain) = (doc.blocks.single() as Block.Table).rows.single()
        assertTrue(red.shade != null && red.shade!! in 0f..1f, "a colored cell is shaded")
        assertNull(white.shade, "white is no color")
        assertTrue(green.shade != null && green.shade!! > red.shade!!, "a darker color is a darker gray")
        assertNull(plain.shade)
    }

    @Test
    fun `hidden table rows drop and a caption is kept`() {
        val doc = extract(
            """<table><caption>Results</caption><tr><td>shown</td></tr><tr style="display:none"><td>hidden</td></tr></table>""",
        )
        val table = doc.blocks.single() as Block.Table
        assertEquals("Results", table.caption)
        assertEquals(listOf(listOf(TableCell("shown"))), table.rows)
    }

    // --- Math (native MathML since 2026) ---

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

    private val emc2 =
        """<math class="mwe-math-element mwe-math-element-block" display="block"><semantics><mrow><mi>E</mi><mo>=</mo><mi>m</mi><msup><mi>c</mi><mn>2</mn></msup></mrow><annotation encoding="application/x-tex">TEXSOURCE</annotation></semantics></math>"""

    private val matrix =
        """<math class="mwe-math-element mwe-math-element-block" display="block"><mrow><mo>(</mo><mtable><mtr><mtd><mn>1</mn></mtd><mtd><mn>0</mn></mtd></mtr></mtable><mo>)</mo></mrow></math>"""

    /** Long division: MathML the reader does not draw. */
    private val longDivision =
        """<math class="mwe-math-element mwe-math-element-block" display="block"><mlongdiv><mn>3</mn><mn>435</mn><mn>145</mn></mlongdiv></math>"""

    private fun allText(doc: ArticleDocument): String = doc.blocks.joinToString("\n") { block ->
        when (block) {
            is Block.Paragraph -> block.spans.joinToString("") { it.text }
            is Block.Equation -> block.spans.joinToString("") { it.text }
            is Block.ListBlock -> block.items.flatMap { it.spans }.joinToString("") { it.text }
            is Block.Blockquote -> block.spans.joinToString("") { it.text }
            is Block.Table -> block.rows.flatten().joinToString(" ") { it.text }
            is Block.Notice -> block.text
            else -> ""
        }
    }

    @Test
    fun `display math in an indented line becomes an equation block`() {
        val doc = extract("<dl><dd>$emc2</dd></dl>")
        val eq = doc.blocks.single() as Block.Equation
        assertEquals("E = mc^{2}", markup(eq.spans))
    }

    @Test
    fun `a paragraph that is only a wrapped display equation becomes one equation`() {
        val doc = extract("""<p><span class="mwe-math-element">$emc2</span></p>""")
        assertTrue(doc.blocks.single() is Block.Equation)
    }

    @Test
    fun `a paragraph mixing prose and a display equation splits in document order`() {
        val doc = extract("<p>Before. $emc2 After.</p>")
        assertEquals(listOf("Paragraph", "Equation", "Paragraph"), doc.blocks.map { it::class.simpleName })
    }

    @Test
    fun `an equation that cannot be drawn leaves a note saying so`() {
        val doc = extract("<p>Consider</p><dl><dd>$longDivision</dd></dl><p>next.</p>")
        assertEquals(Block.Notice(Strings.EN.equationNotShown), doc.blocks[1])
        assertEquals(3, doc.blocks.size)
    }

    @Test
    fun `a matrix becomes a two-dimensional equation`() {
        val doc = extract("<p>Consider</p><dl><dd>$matrix</dd></dl><p>next.</p>")
        val eq = doc.blocks[1] as Block.Equation
        assertTrue(eq.formula.display)
        assertEquals("mtable", HtmlNodes.findFirst(eq.formula.element) { it.name == "mtable" }?.name)
        assertEquals("( 1 0 )", eq.formula.text, "tables read cell by cell")
    }

    @Test
    fun `display equations carry a formula and a one-line reading`() {
        val eq = extract("<dl><dd>$emc2</dd></dl>").blocks.single() as Block.Equation
        assertEquals("E = mc2", eq.formula.text)
        assertTrue(eq.spans.all { it.math }, "the reading is set in the math face")
    }

    @Test
    fun `inline math linearizes inside the sentence`() {
        val doc = extract(
            """<p>Where <math class="mwe-math-element mwe-math-element-inline"><msup><mi>x</mi><mn>2</mn></msup></math> holds.</p>""",
        )
        assertEquals("Where x^{2} holds.", markup((doc.blocks.single() as Block.Paragraph).spans))
    }

    @Test
    fun `inline math that cannot be drawn becomes a muted bracketed note`() {
        val inline = longDivision.replace("mwe-math-element-block", "mwe-math-element-inline").replace(""" display="block"""", "")
        val doc = extract("<p>The division $inline is exact.</p>")
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        assertEquals("The division [equation not shown] is exact.", spans.joinToString("") { it.text })
        assertTrue(spans.single { it.text == Strings.EN.inlineEquationNotShown }.muted)
    }

    @Test
    fun `flat inline math is set in the math face and stays text`() {
        val doc = extract(
            """<p>Where <math class="mwe-math-element mwe-math-element-inline"><msup><mi>x</mi><mn>2</mn></msup></math> holds.</p>""",
        )
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        assertTrue(spans.filter { it.text.trim() == "x" || it.text == "2" }.all { it.math && it.formula == null })
        assertFalse(spans.single { it.text.startsWith("Where") }.math)
    }

    @Test
    fun `math written with the math and mvar templates is set in the math face too`() {
        val doc = extract(
            """<p>A <span class="texhtml">2 × 3</span> matrix times <span class="texhtml mvar" style="font-style:italic;">c</span>.</p>""",
        )
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        assertTrue(spans.single { it.text == "2 × 3" }.math)
        val c = spans.single { it.text == "c" }
        assertTrue(c.math && c.italic, "mvar is an italic variable")
        assertFalse(spans.first().math)
    }

    @Test
    fun `stacked inline math becomes one drawn formula in the sentence`() {
        val inline = matrix.replace("mwe-math-element-block", "mwe-math-element-inline").replace(""" display="block"""", "")
        val frac = """<math class="mwe-math-element mwe-math-element-inline"><mfrac><mi>a</mi><mi>b</mi></mfrac></math>"""
        val doc = extract("<p>Take $frac of the matrix $inline here.</p>")
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        val formulas = spans.mapNotNull { it.formula }
        assertEquals(2, formulas.size)
        assertTrue(formulas.none { it.display })
        assertEquals("Take a/b of the matrix ( 1 0 ) here.", spans.joinToString("") { it.text })
    }

    @Test
    fun `equation source never leaks, wherever the math sits`() {
        val doc = extract(
            """
            <p>Prose $emc2 prose.</p>
            <ul><li>Item $emc2</li></ul>
            <blockquote>Quote $emc2</blockquote>
            <table><tr><td>$emc2</td></tr></table>
            """.trimIndent(),
        )
        assertFalse("TEXSOURCE" in allText(doc), "the TeX annotation must never reach the page")
        assertTrue("E = mc2" in allText(doc), "the equation itself still reads, linearized")
    }

    @Test
    fun `numbered-equation tables yield the equation, not a table`() {
        val doc = extract(
            """<table class="numblk"><tr><td></td><td>$emc2</td><td class="nowrap"><b>(Eq.1)</b></td></tr></table>""",
        )
        assertTrue(doc.blocks.single() is Block.Equation)
    }

    // --- Maintenance tags and equation numbers ---

    @Test
    fun `inline maintenance tags are kept as muted superscript marks`() {
        val doc = extract("""<p>Mercury is toxic.<sup class="noprint Inline-Template Template-Fact" style="white-space:nowrap;">&#91;<i><a href="/wiki/Wikipedia:Citation_needed"><span title="This claim needs references. (May 2026)">citation needed</span></a></i>&#8202;&#93;</sup> More.</p>""")
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        val tag = spans.filter { it.muted }
        assertEquals("[citation needed\u200A]", tag.joinToString("") { it.text })
        assertTrue(tag.all { it.script == Script.SUPER })
        assertFalse(spans.first().muted, "the sentence itself is not muted")
        assertTrue(spans.last().text.endsWith("More."))
    }

    @Test
    fun `maintenance tags in plain-text places read as brackets, not carets`() {
        val doc = extract("""<table><tr><th>Claim</th></tr><tr><td>Toxic<sup class="noprint Inline-Template Template-Fact" style="white-space:nowrap;">&#91;<i><a href="/wiki/Wikipedia:Citation_needed"><span title="This claim needs references. (May 2026)">citation needed</span></a></i>&#8202;&#93;</sup></td></tr></table>""")
        val cell = (doc.blocks.single() as Block.Table).rows[1][0].text
        assertEquals("Toxic[citation needed\u200A]", cell)
    }

    @Test
    fun `numbered equations keep their number beside them`() {
        val doc = extract(
            """<table role="presentation" class="numblk"><tbody><tr><td class="nowrap"><p>$emc2</p></td><td></td>""" +
                """<td class="nowrap"><span id="math_Eq.1" class="reference nourlexpansion" style="font-weight:bold;">Eq.1</span></td></tr></tbody></table>""",
        )
        val eq = doc.blocks.single() as Block.Equation
        assertEquals("(Eq.1)", eq.label)
    }

    @Test
    fun `an equation number already in parentheses is not wrapped twice`() {
        val doc = extract(
            """<table class="numblk"><tr><td></td><td>$emc2</td><td class="nowrap"><b>(2.1)</b></td></tr></table>""",
        )
        assertEquals("(2.1)", (doc.blocks.single() as Block.Equation).label)
    }

    @Test
    fun `display equations outside a numbered block have no number`() {
        assertNull((extract("<dl><dd>$emc2</dd></dl>").blocks.single() as Block.Equation).label)
    }

    // --- Hatnote links ---

    @Test
    fun `hatnote links carry their target title`() {
        val doc = extract(
            """<div class="hatnote">This article is about the constant. For the letter, see """ +
                """<a href="/wiki/Pi_(letter)" title="Pi (letter)">Pi (letter)</a>. For other uses, see """ +
                """<a href="/wiki/Pi_(disambiguation)" title="Pi (disambiguation)">Pi (disambiguation)</a>.</div>""",
        )
        val spans = (doc.blocks.single() as Block.Hatnote).spans
        assertEquals(
            listOf("Pi (letter)" to "Pi (letter)", "Pi (disambiguation)" to "Pi (disambiguation)"),
            spans.filter { it.link != null }.map { it.text to it.link },
        )
        assertEquals(
            "This article is about the constant. For the letter, see Pi (letter). For other uses, see Pi (disambiguation).",
            spans.joinToString("") { it.text },
        )
    }

    @Test
    fun `side-by-side links stay two links`() {
        val doc = extract(
            """<div class="hatnote">See <a href="/wiki/Alpha" title="Alpha">Alpha</a><a href="/wiki/Beta" title="Beta">Beta</a></div>""",
        )
        val links = (doc.blocks.single() as Block.Hatnote).spans.filter { it.link != null }
        assertEquals(listOf("Alpha" to "Alpha", "Beta" to "Beta"), links.map { it.text to it.link })
    }

    @Test
    fun `a link keeps its target across a formula and a line break`() {
        val doc = extract(
            """<div class="hatnote">See <a href="/wiki/Pi" title="Pi">Pi <math><mi>x</mi></math></a> and """ +
                """<a href="/wiki/Foo" title="Foo">Foo<br>Bar</a>.</div>""",
        )
        val spans = (doc.blocks.single() as Block.Hatnote).spans
        assertEquals("Pi x", spans.filter { it.link == "Pi" }.joinToString("") { it.text })
        assertEquals(listOf("Foo Bar"), spans.filter { it.link == "Foo" }.map { it.text })
    }

    @Test
    fun `a cross-reference inside a paragraph keeps its link`() {
        val doc = extract(
            """<p>Mercury is toxic <span role="note" class="hatnote navigation-not-searchable crossreference">(see """ +
                """<a href="/wiki/Mercury_poisoning" title="Mercury poisoning">Mercury poisoning</a>)</span>.</p>""",
        )
        val links = (doc.blocks.single() as Block.Paragraph).spans.mapNotNull { it.link }
        assertEquals(listOf("Mercury poisoning"), links)
    }

    @Test
    fun `body text never carries a link`() {
        val doc = extract("""<p>A <a href="/wiki/Circle" title="Circle">circle</a>.</p>""")
        assertTrue((doc.blocks.single() as Block.Paragraph).spans.all { it.link == null })
    }

    // --- Pictures: alt text and the older thumb markup ---

    @Test
    fun `a picture keeps its alt text for screen readers`() {
        val doc = extract(
            """<figure typeof="mw:File/Thumb"><a href="/wiki/File:A.jpg"><img src="//upload.wikimedia.org/a.jpg" """ +
                """alt="A circle rolling along a line" width="100" height="50"></a><figcaption></figcaption></figure>""",
        )
        assertEquals("A circle rolling along a line", (doc.blocks.single() as Block.Figure).alt)
    }

    @Test
    fun `an older thumb box becomes a figure with its caption`() {
        val doc = extract(
            """<div class="thumb tright"><div class="thumbinner"><span class="calculator-field">""" +
                """<span typeof="mw:File"><a href="/wiki/File:Pi.gif"><img src="//thumb.wikimedia.org/pi.gif" width="360" height="114" alt="Rolling circle"></a></span></span>""" +
                """<div class="thumbcaption">An illustration of the value of pi<div role="radiogroup" style="display:none">""" +
                """<span>1</span><span>Animated</span><span>Static</span></div></div></div></div>""",
        )
        val figure = doc.blocks.single() as Block.Figure
        assertEquals("https://thumb.wikimedia.org/pi.gif", figure.src)
        assertEquals("An illustration of the value of pi", figure.caption)
    }

    @Test
    fun `a multiple-image box shows every picture with its own caption`() {
        val doc = extract(
            """<div class="thumb tmulti floatright"><div class="thumbinner multiimageinner">""" +
                """<div class="trow"><div class="tsingle"><div class="thumbimage"><span typeof="mw:File"><img src="//thumb.wikimedia.org/a.jpg" width="200" height="100"></span></div>""" +
                """<div class="thumbcaption">First</div></div></div>""" +
                """<div class="trow"><div class="tsingle"><div class="thumbimage"><span typeof="mw:File"><img src="//thumb.wikimedia.org/b.jpg" width="200" height="80"></span></div>""" +
                """<div class="thumbcaption">Second</div></div></div></div></div>""",
        )
        val figures = doc.blocks.map { it as Block.Figure }
        assertEquals(
            listOf("https://thumb.wikimedia.org/a.jpg" to "First", "https://thumb.wikimedia.org/b.jpg" to "Second"),
            figures.map { it.src to it.caption },
        )
    }

    @Test
    fun `a multiple-image box's shared caption goes under its last picture`() {
        val doc = extract(
            """<div class="thumb tmulti"><div class="thumbinner multiimageinner"><div class="trow">""" +
                """<div class="tsingle"><div class="thumbimage"><img src="//thumb.wikimedia.org/a.jpg" width="114" height="119"></div></div>""" +
                """<div class="tsingle"><div class="thumbimage"><img src="//thumb.wikimedia.org/b.jpg" width="170" height="119"></div></div></div>""" +
                """<div class="trow"><div class="thumbcaption">The red and blue sinusoids</div></div></div></div>""",
        )
        assertEquals(listOf(null, "The red and blue sinusoids"), doc.blocks.map { (it as Block.Figure).caption })
    }

    @Test
    fun `a location map keeps every pin and names the places`() {
        val doc = extract(
            """<div class="locmap noresize thumb floatright"><div class="thumbinner"><div style="position:relative;width:300px">""" +
                """<span typeof="mw:File"><img alt="Mines" src="//thumb.wikimedia.org/americas.png" width="300" height="339"></span>""" +
                """<div class="od notheme" style="top:12.5%;left:90%"><div class="id"><img alt="Idrija" src="//thumb.wikimedia.org/pin.png" width="8" height="8"></div>""" +
                """<div class="pl"><div><a href="/wiki/Idrija" title="Idrija">Idrija</a></div></div></div>""" +
                """<div class="od notheme" style="top:50%;left:25%"><div class="id"><img alt="Oruro" src="//thumb.wikimedia.org/pin.png" width="8" height="8"></div>""" +
                """<div class="pr"><div><a href="/wiki/Oruro" title="Oruro">Oruro</a></div></div></div>""" +
                """</div><div class="thumbcaption">Silver mines (crossed pickaxes)</div></div></div>""",
        )
        val map = doc.blocks.single() as Block.Figure
        assertEquals("https://thumb.wikimedia.org/americas.png", map.src)
        assertEquals(listOf(Marker(0.9f, 0.125f), Marker(0.25f, 0.5f)), map.markers)
        assertEquals("Silver mines (crossed pickaxes). Marked: Idrija, Oruro.", map.caption)
    }

    @Test
    fun `a hidden block shows nothing`() {
        val doc = extract("""<div style="display: none"><p>Hidden</p></div><p>Shown</p>""")
        assertEquals(listOf("Shown"), doc.blocks.map { (it as Block.Paragraph).spans.joinToString("") { s -> s.text } })
    }

    // --- Display math outside paragraphs ---

    /** One step of the Gauss–Legendre iteration, as the Pi article quotes it. */
    private val gaussLegendre =
        """<math display="block"><mrow><msub><mi>a</mi><mrow><mi>n</mi><mo>+</mo><mn>1</mn></mrow></msub><mo>=</mo>""" +
            """<mfrac><mrow><msub><mi>a</mi><mi>n</mi></msub><mo>+</mo><msub><mi>b</mi><mi>n</mi></msub></mrow><mn>2</mn></mfrac></mrow></math>"""

    @Test
    fun `display math in a blockquote keeps its display layout`() {
        val doc = extract("<blockquote><p>Iterate:</p>$gaussLegendre</blockquote>")
        val formula = (doc.blocks.single() as Block.Blockquote).spans.mapNotNull { it.formula }.single()
        assertTrue(formula.display)
    }

    @Test
    fun `display math in a list item keeps its display layout`() {
        val doc = extract("<ul><li>Then $gaussLegendre until done.</li></ul>")
        val formula = (doc.blocks.single() as Block.ListBlock).items.single().spans.mapNotNull { it.formula }.single()
        assertTrue(formula.display)
    }

    @Test
    fun `stacked inline math stays inline`() {
        val doc = extract("<p>Here ${gaussLegendre.replace(" display=\"block\"", "")} holds.</p>")
        val formula = (doc.blocks.single() as Block.Paragraph).spans.mapNotNull { it.formula }.single()
        assertFalse(formula.display)
    }

    // --- What the reader leaves out says so ---

    @Test
    fun `sections without a name are counted, not lost from the sentence`() {
        val lines = Omissions.lines(listOf(Omitted(OmissionKind.SECTION, "Notes"), Omitted(OmissionKind.SECTION, "")))
        assertEquals(listOf("2 sections aren't shown in this reader."), lines)
    }

    @Test
    fun `a gallery box with nothing the reader can show leaves a note`() {
        val doc = extract(
            """<ul class="gallery"><li class="gallerybox"><div class="thumb"><video width="220" height="124">""" +
                """<source src="https://upload.wikimedia.org/v.webm"></video></div><div class="gallerytext">Launch</div></li></ul>""",
        )
        assertEquals(listOf("A video isn't shown in this reader."), (doc.blocks.single() as Block.Omission).lines())
    }

    @Test
    fun `a gallery box holding a sound plays it`() {
        val doc = extract(
            """<ul class="gallery"><li class="gallerybox"><div class="thumb"><audio>""" +
                """<source src="https://upload.wikimedia.org/a.mp3" type="audio/mpeg"></audio></div><div class="gallerytext">Call</div></li></ul>""",
        )
        assertTrue(doc.blocks.single() is Block.Audio, doc.blocks.toString())
    }

    @Test
    fun `a box dropped from inside a paragraph is noted in place`() {
        val doc = extract("""<p>See <div class="navbox"><div class="navbox-title">Moons</div></div> here.</p>""")
        val spans = (doc.blocks.single() as Block.Paragraph).spans
        assertEquals("[A navigation box isn't shown in this reader.]", spans.filter { it.muted }.joinToString("") { it.text })
        assertTrue(spans.last().text.endsWith("here."))
    }

    private fun omission(doc: ArticleDocument): Block.Omission = doc.blocks.filterIsInstance<Block.Omission>().single()

    @Test
    fun `adjacent dropped sections share one note`() {
        val doc = extract(
            """
            <p>Body.</p>
            <h2 id="See_also">See also</h2><ul><li>x</li></ul>
            <h2 id="References">References</h2><ol><li>r</li></ol>
            <h2 id="External_links">External links</h2><ul><li>e</li></ul>
            """.trimIndent(),
        )
        assertEquals(listOf("Paragraph", "Omission"), doc.blocks.map { it::class.simpleName })
        assertEquals(
            listOf("The See also, References and External links sections aren't shown in this reader."),
            omission(doc).lines(),
        )
    }

    @Test
    fun `a single dropped section reads in the singular`() {
        val doc = extract("<p>Body.</p><h2 id=\"References\">References</h2><ol><li>r</li></ol>")
        assertEquals(listOf("The References section isn't shown in this reader."), omission(doc).lines())
    }

    @Test
    fun `a dropped section between kept ones is noted where it was`() {
        val doc = extract(
            "<h2 id=\"A\">A</h2><p>a</p><h2 id=\"See_also\">See also</h2><ul><li>x</li></ul><h2 id=\"Notes\">Notes</h2><p>n</p>",
        )
        assertEquals(listOf("Heading", "Paragraph", "Omission", "Heading", "Paragraph"), doc.blocks.map { it::class.simpleName })
    }

    @Test
    fun `navigation boxes are counted and sidebars named`() {
        val nav = """<div class="navbox"><table><tr><th class="navbox-title">T</th></tr><tr><td>n</td></tr></table></div>"""
        val doc = extract(
            """
            <table class="sidebar"><tbody><tr><td class="sidebar-pretitle">Part of a series on</td></tr>
            <tr><th class="sidebar-title-with-pretitle">Pollution</th></tr><tr><td>s</td></tr></tbody></table>
            <p>Body.</p>
            $nav
            $nav
            $nav
            """.trimIndent(),
        )
        val notes = doc.blocks.filterIsInstance<Block.Omission>()
        assertEquals(listOf("Omission", "Paragraph", "Omission"), doc.blocks.map { it::class.simpleName })
        assertEquals(listOf("The sidebar “Part of a series on Pollution” isn't shown in this reader."), notes[0].lines())
        assertEquals(listOf("3 navigation boxes aren't shown in this reader."), notes[1].lines())
    }

    @Test
    fun `adjacent sidebars are named together`() {
        val bar = { t: String -> """<table class="sidebar"><tbody><tr><th class="sidebar-title">$t</th></tr><tr><td>s</td></tr></tbody></table>""" }
        val doc = extract("<p>a</p>${bar("Anarchism")}${bar("Individualism")}<p>b</p>")
        assertEquals(
            listOf("The sidebars “Anarchism” and “Individualism” aren't shown in this reader."),
            omission(doc).lines(),
        )
    }

    @Test
    fun `different kinds left out together get one line each`() {
        val doc = extract(
            """
            <p>Body.</p>
            <div class="navbox"><table><tr><th class="navbox-title">T</th></tr></table></div>
            <h2 id="References">References</h2><ol><li>r</li></ol>
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                "A navigation box isn't shown in this reader.",
                "The References section isn't shown in this reader.",
            ),
            omission(doc).lines(),
        )
    }

    @Test
    fun `an unknown block with visible content is noted, an empty one is not`() {
        val doc = extract("<p>Before.</p><widget>Some interactive thing</widget><link rel=\"x\"><meta name=\"y\"><p>After.</p>")
        assertEquals(listOf("Paragraph", "Omission", "Paragraph"), doc.blocks.map { it::class.simpleName })
        assertEquals(listOf("Part of the article here isn't shown in this reader."), omission(doc).lines())
    }

    @Test
    fun `charts are named as such`() {
        val chart = extract("<p>a</p><svg><text>Revenue</text></svg><p>b</p>")
        assertEquals(listOf("A chart isn't shown in this reader."), omission(chart).lines())
    }

    @Test
    fun `a timeline drawn as an image shows as a figure, one without is noted`() {
        val drawn = extract(
            "<p>a</p><div class=\"timeline-wrapper\"><map name=\"m\"></map><img usemap=\"#m\" src=\"//upload.wikimedia.org/wikipedia/en/timeline/t.png\"></div><p>b</p>",
        )
        assertEquals("https://upload.wikimedia.org/wikipedia/en/timeline/t.png", (drawn.blocks[1] as Block.Figure).src)
        val missing = extract("<p>a</p><div class=\"timeline-wrapper\"><map name=\"m\"></map></div><p>b</p>")
        assertEquals(listOf("A timeline isn't shown in this reader."), omission(missing).lines())
    }

    @Test
    fun `media that cannot be played is noted`() {
        val doc = extract(
            "<p>a</p><figure><video width=\"320\"><source src=\"https://upload.wikimedia.org/v.webm\"></video><figcaption>Launch</figcaption></figure><p>b</p>",
        )
        assertEquals(listOf("A video isn't shown in this reader."), omission(doc).lines())
    }

    @Test
    fun `message boxes become banners without their call to action`() {
        val doc = extract(
            """
            <table class="box-Technical plainlinks metadata ambox ambox-style" role="presentation"><tbody><tr>
            <td class="mbox-image"><img src="//thumb.wikimedia.org/a.png" width="40" height="40"></td>
            <td class="mbox-text"><div class="mbox-text-span">This article <b>may be too technical</b>.<span class="hide-when-compact"> Please <a href="/e">help improve it</a>.</span> <span class="date-container"><i>(<span class="date">November 2025</span>)</i></span><span class="hide-when-compact"><i> (<small>Learn how and when to remove this message</small>)</i></span></div></td>
            </tr></tbody></table>
            <p>Body.</p>
            """.trimIndent(),
        )
        val banner = doc.blocks.first() as Block.Banner
        assertEquals("This article may be too technical. (November 2025)", banner.spans.joinToString("") { it.text })
        assertTrue(banner.spans.any { it.bold })
    }

    @Test
    fun `pointer hatnotes are shown as plain text`() {
        val doc = extract("""<div class="hatnote">Main article: <a href="/wiki/Fourier_series">Fourier series</a></div><p>Body.</p>""")
        val note = doc.blocks.first() as Block.Hatnote
        assertEquals("Main article: Fourier series", note.spans.joinToString("") { it.text })
    }

    @Test
    fun `preformatted text keeps its lines and spaces`() {
        val doc = extract("<pre>  10 PRINT \"HI\"\n  20 GOTO 10</pre>")
        assertEquals(Block.Preformatted("  10 PRINT \"HI\"\n  20 GOTO 10"), doc.blocks.single())
    }

    @Test
    fun `horizontal rules become dividers`() {
        val doc = extract("<p>a</p><hr><p>b</p>")
        assertEquals(listOf("Paragraph", "Divider", "Paragraph"), doc.blocks.map { it::class.simpleName })
    }

    @Test
    fun `line breaks inside a paragraph are kept`() {
        val doc = extract("<p>Four score and seven years ago<br>our fathers brought forth<br/> <br>on this continent</p>")
        val text = (doc.blocks.single() as Block.Paragraph).spans.joinToString("") { it.text }
        assertEquals("Four score and seven years ago\nour fathers brought forth\non this continent", text)
    }

    // --- Unknowns & containers ---

    @Test
    fun `unknown blocks are noted and transparent containers recurse`() {
        val doc = extract(
            """
            <div class="mw-parser-output">
            <aside>ASIDE_NOISE</aside>
            <div><p>nested para</p></div>
            <audio src="x.ogg">AUDIO</audio>
            </div>
            """.trimIndent(),
        )
        assertEquals(listOf("Omission", "Paragraph", "Omission"), doc.blocks.map { it::class.simpleName })
        assertEquals(listOf(InlineSpan("nested para")), (doc.blocks[1] as Block.Paragraph).spans)
        assertEquals(listOf("Part of the article here isn't shown in this reader."), (doc.blocks[0] as Block.Omission).lines())
        assertEquals(listOf("An audio clip isn't shown in this reader."), (doc.blocks[2] as Block.Omission).lines())
        assertFalse("ASIDE_NOISE" in allText(doc))
    }

    @Test
    fun `display-none elements contribute no text`() {
        // Wikipedia hides microformat spans (e.g. bday "(1867-11-07)") with
        // inline display:none; the model carries no styles, so they must be
        // skipped at extraction or they leak as duplicate text.
        val doc = extract("""<p>Born <span style="display:none">(1867-11-07)</span>7 November 1867</p>""")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals("Born 7 November 1867", para.spans.joinToString("") { it.text })
    }

    @Test
    fun `display-none matching is case-insensitive`() {
        val doc = extract("""<p>A<span style="Display : None">HIDDEN</span>B</p>""")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals("AB", para.spans.joinToString("") { it.text })
    }
}
