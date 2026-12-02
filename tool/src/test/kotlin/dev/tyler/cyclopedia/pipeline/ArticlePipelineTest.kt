package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.pipeline.TreeTestSupport.elementsNamed
import dev.tyler.cyclopedia.pipeline.TreeTestSupport.flatText
import dev.tyler.cyclopedia.pipeline.TreeTestSupport.process
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Port of the May HtmlProcessorTest (28 tests) onto the native substrate —
 * semantics preserved, assertions re-expressed against the tree instead of
 * HTML strings. Two WebView-era tests (stylesheet injection, viewport meta)
 * have no counterpart and are retired. The dimension-strip test is REVERSED
 * per 03 §1.8: the model keeps width/height for aspect-ratio placeholders.
 */
class ArticlePipelineTest {

    // --- Appendix dropping ---

    @Test
    fun `drops see-also section until next h2`() {
        val out = process(
            """
            <p>Body para.</p>
            <h2 id="See_also">See also</h2>
            <ul><li>foo</li><li>bar</li></ul>
            <p>Drop me too.</p>
            <h2 id="History">History</h2>
            <p>Keep history.</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("See also" in text, "see-also heading should be gone")
        assertFalse("foo" in text, "see-also list should be gone")
        assertFalse("Drop me too." in text, "paragraph between sections dropped")
        assertTrue("History" in text, "history h2 kept")
        assertTrue("Keep history." in text, "history body kept")
    }

    @Test
    fun `drops appendix when id is on headline span`() {
        val out = process(
            """
            <p>Intro.</p>
            <h2><span class="mw-headline" id="References">References</span></h2>
            <ol class="references"><li>cite 1</li></ol>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("References" in text)
        assertFalse("cite 1" in text)
        assertTrue("Intro." in text)
    }

    @Test
    fun `keeps notes section`() {
        val out = process(
            """
            <h2 id="Notes">Notes</h2>
            <p>important notes</p>
            <h2 id="See_also">See also</h2>
            <ul><li>x</li></ul>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertTrue("Notes" in text, "notes heading kept")
        assertTrue("important notes" in text, "notes body kept")
        assertFalse("See also" in text, "see-also dropped")
    }

    @Test
    fun `drops all listed appendix ids`() {
        for (id in listOf("See_also", "References", "External_links", "Further_reading")) {
            val out = process(
                """
                <p>before</p>
                <h2 id="$id">$id label</h2>
                <p>section content for $id</p>
                """.trimIndent(),
            )
            val text = flatText(out)
            assertFalse("section content for $id" in text, "section $id should be dropped")
            assertTrue("before" in text, "before kept for $id")
        }
    }

    // --- Link unwrapping ---

    @Test
    fun `unwraps all anchors to plain text`() {
        val out = process("""<p>Hello <a href="/wiki/World">world</a> and <a href="#x">friends</a>.</p>""")
        assertEquals(emptyList(), elementsNamed(out, "a"), "no anchors survive")
        assertTrue("Hello world and friends." in flatText(out), "text preserved in flow")
    }

    @Test
    fun `anchor wrapping an image becomes bare image`() {
        val out = process("""<p><a href="/wiki/File:Foo.jpg"><img src="//upload.wikimedia.org/x.jpg"></a></p>""")
        assertEquals(emptyList(), elementsNamed(out, "a"))
        assertEquals(1, elementsNamed(out, "img").size)
    }

    // --- Image fixups ---

    @Test
    fun `protocol-relative images get https prefix`() {
        val out = process("""<img src="//upload.wikimedia.org/wikipedia/commons/x.png">""")
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/x.png",
            elementsNamed(out, "img").single().attrs["src"],
        )
    }

    @Test
    fun `utm tracking parameters are stripped from image srcs`() {
        val out = process(
            """<img src="//thumb.wikimedia.org/wikipedia/commons/thumb/a/a5/X.jpg/500px-X.jpg?utm_source=en.wikipedia.org&amp;utm_campaign=parser&amp;utm_content=thumbnail">""",
        )
        assertEquals(
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a5/X.jpg/500px-X.jpg",
            elementsNamed(out, "img").single().attrs["src"],
        )
    }

    @Test
    fun `non-tracking query parameters survive the utm strip`() {
        val out = process(
            """<img src="https://maps.wikimedia.org/img/osm-intl,13,1,2,250x200.png?lang=en&amp;utm_source=x&amp;domain=en.wikipedia.org&amp;groups=_abc">""",
        )
        assertEquals(
            "https://maps.wikimedia.org/img/osm-intl,13,1,2,250x200.png?lang=en&domain=en.wikipedia.org&groups=_abc",
            elementsNamed(out, "img").single().attrs["src"],
        )
    }

    @Test
    fun `video posters and media sources are normalized like image srcs`() {
        val out = process(
            """<video poster="//thumb.wikimedia.org/p.jpg?utm_source=x"><source src="//upload.wikimedia.org/a.webm"></video>""" +
                """<audio><source src="//upload.wikimedia.org/a.mp3?utm_campaign=y"></audio>""",
        )
        assertEquals("https://thumb.wikimedia.org/p.jpg", elementsNamed(out, "video").single().attrs["poster"])
        assertEquals(
            listOf("https://upload.wikimedia.org/a.webm", "https://upload.wikimedia.org/a.mp3"),
            elementsNamed(out, "source").map { it.attrs["src"] },
        )
    }

    @Test
    fun `absolute image srcs unchanged`() {
        val out = process("""<img src="https://example.com/x.png">""")
        assertEquals("https://example.com/x.png", elementsNamed(out, "img").single().attrs["src"])
    }

    @Test
    fun `srcset attributes removed`() {
        val out = process("""<img src="//x/a.png" srcset="//x/a@2x.png 2x" data-srcset="//x/a@3x.png 3x">""")
        val img = elementsNamed(out, "img").single()
        assertNull(img.attrs["srcset"])
        assertNull(img.attrs["data-srcset"])
        assertEquals("https://x/a.png", img.attrs["src"])
    }

    @Test
    fun `keeps explicit dimensions for aspect-ratio placeholders`() {
        // REVERSED vs May (03 §1.8): the native model needs width/height so a
        // pending image reserves correct space and a failed one drops whole.
        val out = process("""<img src="//x/a.png" width="250" height="271" style="--mw-file-upright: 1">""")
        val img = elementsNamed(out, "img").single()
        assertEquals("250", img.attrs["width"])
        assertEquals("271", img.attrs["height"])
        assertEquals("https://x/a.png", img.attrs["src"])
    }

    @Test
    fun `noscript fallback promotes its img`() {
        val out = process("""<noscript><img src="//x/fallback.png"></noscript>""")
        assertEquals(emptyList(), elementsNamed(out, "noscript"), "no noscript survives")
        assertEquals("https://x/fallback.png", elementsNamed(out, "img").single().attrs["src"])
    }

    @Test
    fun `empty noscript is dropped not promoted`() {
        val out = process("""<p>before</p><noscript></noscript><p>after</p>""")
        assertEquals(emptyList(), elementsNamed(out, "noscript"))
        val text = flatText(out)
        assertTrue("before" in text)
        assertTrue("after" in text)
    }

    // --- Clutter stripping ---

    @Test
    fun `removes editsection spans`() {
        val out = process("""<h2 id="History">History<span class="mw-editsection">[edit]</span></h2><p>x</p>""")
        val text = flatText(out)
        assertFalse("[edit]" in text)
        assertTrue("History" in text)
    }

    @Test
    fun `removes all clutter selectors`() {
        val out = process(
            """
            <div class="navbox">NAVBOX_CONTENT</div>
            <div class="vertical-navbox">VNAVBOX_CONTENT</div>
            <div class="metadata">METADATA_CONTENT</div>
            <div class="mw-empty-elt">EMPTY_CONTENT</div>
            <div class="noprint">NOPRINT_CONTENT</div>
            <div class="toc">TOC_CONTENT</div>
            <p>KEEP_CONTENT</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        for (sentinel in listOf(
            "NAVBOX_CONTENT", "VNAVBOX_CONTENT", "METADATA_CONTENT",
            "EMPTY_CONTENT", "NOPRINT_CONTENT", "TOC_CONTENT",
        )) {
            assertFalse(sentinel in text, "clutter '$sentinel' stripped")
        }
        assertTrue("KEEP_CONTENT" in text)
    }

    @Test
    fun `galleries survive the pipeline so they can extract as figures`() {
        // Reverses v1's resolution 4 (round 1, item 5): a gallery is a stack of figures now.
        val out = process(
            """
            <ul class="gallery mw-gallery-packed"><li class="gallerybox">GALLERY_ITEM</li></ul>
            <p>BODY_TEXT</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertTrue("GALLERY_ITEM" in text)
        assertTrue("BODY_TEXT" in text)
    }

    // --- Pipeline composition ---

    @Test
    fun `pipeline leaves no anchors and drops appendix`() {
        val out = process(
            """
            <p><a href="/wiki/Cat">Cats</a> are mammals.</p>
            <h2 id="See_also">See also</h2>
            <ul><li><a href="/wiki/Dog">Dog</a></li></ul>
            """.trimIndent(),
        )
        assertEquals(emptyList(), elementsNamed(out, "a"))
        val text = flatText(out)
        assertFalse("See also" in text)
        assertFalse("Dog" in text)
        assertTrue("Cats are mammals." in text)
    }

    @Test
    fun `empty input produces empty root`() {
        val out = process("")
        assertEquals(emptyList(), out.children)
    }

    // --- Modern heading-wrapper structure ---

    @Test
    fun `drops wrapped appendix until next wrapped heading`() {
        val out = process(
            """
            <p>Body para.</p>
            <div class="mw-heading mw-heading2"><h2 id="See_also">See also</h2></div>
            <ul><li>SEE_ALSO_ITEM</li></ul>
            <p>SEE_ALSO_PARA</p>
            <div class="mw-heading mw-heading2"><h2 id="Notes">Notes</h2></div>
            <p>NOTES_PARA</p>
            <div class="mw-heading mw-heading2"><h2 id="External_links">External links</h2></div>
            <ul><li>EXT_LINK_ITEM</li></ul>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("See also" in text, "see-also wrapper dropped")
        assertFalse("SEE_ALSO_ITEM" in text)
        assertFalse("SEE_ALSO_PARA" in text)
        assertTrue("Notes" in text, "notes kept")
        assertTrue("NOTES_PARA" in text)
        assertFalse("External links" in text, "external-links wrapper dropped")
        assertFalse("EXT_LINK_ITEM" in text)
        assertTrue("Body para." in text)
    }

    @Test
    fun `drops series sidebar chrome`() {
        val out = process(
            """
            <table class="sidebar sidebar-collapse"><tbody>
              <tr><td>SIDEBAR_NAV_CONTENT</td></tr>
            </tbody></table>
            <p>BODY_TEXT</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("SIDEBAR_NAV_CONTENT" in text, "sidebar dropped")
        assertTrue("BODY_TEXT" in text)
    }

    @Test
    fun `keeps hatnotes and dablinks but drops the redirect message`() {
        val out = process(
            """
            <div class="hatnote">For other uses, see X.</div>
            <div class="dablink">DABLINK_TEXT</div>
            <div class="redirectMsg">REDIRECT_TEXT</div>
            <p>BODY_TEXT</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertTrue("For other uses, see X." in text, "pointer notes are shown, unlinked")
        assertTrue("DABLINK_TEXT" in text)
        assertFalse("REDIRECT_TEXT" in text)
        assertTrue("BODY_TEXT" in text)
    }

    @Test
    fun `strips inline reference markers`() {
        val out = process(
            """
            <p>Einstein won the Nobel Prize<sup class="reference">[7]</sup> in 1921.</p>
            <p>He also did<sup id="ref-2" class="reference">[ref]</sup> other things.</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("[7]" in text, "inline [7] dropped")
        assertFalse("[ref]" in text, "inline [ref] dropped")
        assertTrue("Einstein won the Nobel Prize" in text)
        assertTrue("in 1921." in text)
    }

    @Test
    fun `non-reference sup tags are preserved`() {
        val out = process("""<p>E = mc<sup>2</sup></p>""")
        val sup = elementsNamed(out, "sup").single()
        assertEquals("2", flatText(sup))
    }

    // --- Infobox reflow ---

    private fun order(root: dev.tyler.cyclopedia.parser.HtmlNode, vararg needles: String): List<Int> {
        val text = flatText(root)
        return needles.map { text.indexOf(it) }
    }

    @Test
    fun `infobox moves below first paragraph`() {
        val out = process(
            """
            <div class="mw-parser-output">
            <table class="infobox"><caption>INFOBOX_CAPTION</caption></table>
            <p>LEAD_PARAGRAPH text.</p>
            <p>Second paragraph.</p>
            </div>
            """.trimIndent(),
        )
        val (lead, infobox, second) = order(out, "LEAD_PARAGRAPH", "INFOBOX_CAPTION", "Second paragraph.")
        assertTrue(lead >= 0, "lead exists")
        assertTrue(infobox >= 0, "infobox exists")
        assertTrue(lead < infobox, "lead before infobox")
        assertTrue(infobox < second, "infobox before second para")
    }

    @Test
    fun `reflow skips blank paragraphs to find real lead`() {
        val out = process(
            """
            <div class="mw-parser-output">
            <table class="infobox"><caption>INFOBOX_CAPTION</caption></table>
            <p>   </p>
            <p>REAL_LEAD content.</p>
            </div>
            """.trimIndent(),
        )
        val (lead, infobox) = order(out, "REAL_LEAD", "INFOBOX_CAPTION")
        assertTrue(lead in 0 until infobox)
    }

    @Test
    fun `reflow is no-op when there is no infobox`() {
        val out = process(
            """
            <div class="mw-parser-output">
            <p>LEAD only.</p>
            </div>
            """.trimIndent(),
        )
        assertTrue("LEAD only." in flatText(out))
        assertEquals(emptyList(), elementsNamed(out, "table"))
    }

    @Test
    fun `reflow is no-op when there is no lead paragraph`() {
        val out = process(
            """
            <div class="mw-parser-output">
            <table class="infobox"><caption>INFOBOX_CAPTION</caption></table>
            </div>
            """.trimIndent(),
        )
        assertTrue("INFOBOX_CAPTION" in flatText(out))
    }

    @Test
    fun `heading3 subsection in appendix is also dropped`() {
        val out = process(
            """
            <div class="mw-heading mw-heading2"><h2 id="References">References</h2></div>
            <div class="mw-heading mw-heading3"><h3 id="Notes_subsec">Notes</h3></div>
            <p>SUBSECTION_BODY</p>
            <div class="mw-heading mw-heading2"><h2 id="Next">Next</h2></div>
            <p>NEXT_BODY</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("References" in text)
        assertFalse("SUBSECTION_BODY" in text)
        assertTrue("Next" in text)
        assertTrue("NEXT_BODY" in text)
    }

    @Test
    fun `every hatnote survives, links stripped`() {
        val out = process(
            """
            <div class="hatnote">Not to be confused with <a href="/wiki/Y">Y</a>.</div>
            <div class="hatnote">Main article: <a href="/wiki/Z">Z</a></div>
            <p>BODY_TEXT</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertTrue("Not to be confused with Y" in text)
        assertTrue("Main article: Z" in text)
        assertEquals(emptyList(), elementsNamed(out, "a"))
    }

    @Test
    fun `inline maintenance tags survive while other print-hidden chrome drops`() {
        val out = process(
            """<p>Toxic.<sup class="noprint Inline-Template Template-Fact" style="white-space:nowrap;">&#91;<i><a href="/wiki/Wikipedia:Citation_needed"><span title="This claim needs references. (May 2026)">citation needed</span></a></i>&#8202;&#93;</sup> <span class="noprint">NOPRINT_CHROME</span></p>""",
        )
        val text = flatText(out)
        assertTrue("[citation needed" in text, text)
        assertFalse("NOPRINT_CHROME" in text)
        assertEquals(emptyList(), elementsNamed(out, "a"))
    }

    // --- Hatnote links: the one place a link survives ---

    @Test
    fun `hatnote links keep their target while every other link is unwrapped`() {
        val out = process(
            """<div class="hatnote">For the letter, see <a href="/wiki/Pi_(letter)" title="Pi (letter)">Pi (letter)</a>.</div>""" +
                """<p>A <a href="/wiki/Circle" title="Circle">circle</a>.</p>""",
        )
        assertEquals(emptyList(), elementsNamed(out, "a"))
        val links = elementsNamed(out, ArticlePipeline.LINK)
        assertEquals(listOf("Pi (letter)"), links.map { it.attrs["data-title"] })
        assertEquals("Pi (letter)", flatText(links.single()))
    }

    @Test
    fun `dablink pointers are links too`() {
        val out = process("""<div class="dablink">Not to be confused with <a href="/wiki/Pie" title="Pie">Pie</a>.</div>""")
        assertEquals(listOf("Pie"), elementsNamed(out, ArticlePipeline.LINK).map { it.attrs["data-title"] })
    }

    @Test
    fun `hatnote links to non-articles, missing pages, other wikis and this page stay plain`() {
        val out = process(
            """<div role="note" class="hatnote">See <a href="/wiki/Help:IPA" title="Help:IPA">IPA</a>, """ +
                """<a href="/w/index.php?title=Nope&amp;action=edit&amp;redlink=1" class="new" title="Nope (page does not exist)">Nope</a>, """ +
                """<a href="https://fr.wikipedia.org/wiki/Pi" class="extiw" title="fr:Pi">fr</a> and <a href="#History">History</a>.</div>""",
        )
        assertEquals(emptyList(), elementsNamed(out, ArticlePipeline.LINK))
        assertEquals(emptyList(), elementsNamed(out, "a"))
        assertTrue("See IPA, Nope, fr and History." in flatText(out), flatText(out))
    }

    @Test
    fun `talk pages, drafts and other non-article namespaces stay plain`() {
        val hrefs = listOf("Help_talk:IPA", "Draft:Foo", "Portal_talk:Foo", "File_talk:X.jpg", "TimedText:X.webm", "Event:Foo", "Talk:Pi")
        val out = process(
            """<div class="hatnote">""" + hrefs.joinToString(" ") { """<a href="/wiki/$it" title="${it.replace('_', ' ')}">$it</a>""" } + "</div>",
        )
        assertEquals(emptyList(), elementsNamed(out, ArticlePipeline.LINK).map { it.attrs["data-title"] })
    }

    @Test
    fun `a link to a section of another article opens that article`() {
        val out = process("""<div class="hatnote">Main article: <a href="/wiki/Pi#History" title="Pi">History of pi</a></div>""")
        assertEquals(listOf("Pi"), elementsNamed(out, ArticlePipeline.LINK).map { it.attrs["data-title"] })
    }

    @Test
    fun `without a title attribute the target comes from the address`() {
        val out = process("""<div class="hatnote">See <a href="/wiki/C%2B%2B_(programming_language)#Syntax">C++</a>.</div>""")
        assertEquals(listOf("C++ (programming language)"), elementsNamed(out, ArticlePipeline.LINK).map { it.attrs["data-title"] })
    }

    // --- Omission markers: what is left out says so, in place ---

    private fun omissions(root: dev.tyler.cyclopedia.parser.HtmlNode): List<Pair<String?, String?>> =
        elementsNamed(root, ArticlePipeline.OMITTED).map { it.attrs["data-kind"] to it.attrs["data-label"] }

    @Test
    fun `a dropped appendix section leaves a marker naming it`() {
        val out = process(
            """
            <p>Body.</p>
            <div class="mw-heading mw-heading2"><h2 id="See_also">See also</h2><span class="mw-editsection">[edit]</span></div>
            <ul><li>SEE_ALSO_ITEM</li></ul>
            <div class="mw-heading mw-heading2"><h2 id="References">References</h2></div>
            <ol><li>REF</li></ol>
            <div class="mw-heading mw-heading2"><h2 id="External_links">External <i>links</i></h2></div>
            """.trimIndent(),
        )
        assertEquals(
            listOf("section" to "See also", "section" to "References", "section" to "External links"),
            omissions(out),
        )
        assertFalse("SEE_ALSO_ITEM" in flatText(out))
    }

    @Test
    fun `a navigation box leaves a marker with its title`() {
        val out = process(
            """
            <p>Body.</p>
            <div role="navigation" class="navbox"><table><tr><th class="navbox-title">Chemical <a href="/x">elements</a></th></tr>
            <tr><td>NAV_ITEMS</td></tr></table></div>
            """.trimIndent(),
        )
        assertEquals(listOf("navbox" to "Chemical elements"), omissions(out))
        assertFalse("NAV_ITEMS" in flatText(out))
    }

    @Test
    fun `a series sidebar leaves a marker with its pretitle and title`() {
        val out = process(
            """
            <table class="sidebar nomobile"><tbody>
              <tr><td class="sidebar-pretitle">Part of a series on</td></tr>
              <tr><th class="sidebar-title-with-pretitle">Pollution</th></tr>
              <tr><td>SIDEBAR_NAV_CONTENT</td></tr>
            </tbody></table>
            <p>BODY_TEXT</p>
            """.trimIndent(),
        )
        assertEquals(listOf("sidebar" to "Part of a series on Pollution"), omissions(out))
        assertFalse("SIDEBAR_NAV_CONTENT" in flatText(out))
    }

    @Test
    fun `boxes of links to other projects leave a marker`() {
        val out = process(
            """<div class="side-box metadata side-box-right"><div class="side-box-text">Wikimedia Commons has media related to X.</div></div><p>B</p>""",
        )
        assertEquals(listOf("links" to ""), omissions(out))
    }

    @Test
    fun `article message boxes survive the pipeline`() {
        val out = process(
            """
            <table class="box-Technical plainlinks metadata ambox ambox-style" role="presentation"><tbody><tr>
            <td class="mbox-image"><img src="//thumb.wikimedia.org/a.png" width="40" height="40"></td>
            <td class="mbox-text"><div class="mbox-text-span">This article <b>may be too technical</b>.<span class="hide-when-compact"> Please help improve it.</span></div></td>
            </tr></tbody></table>
            <p>BODY</p>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertTrue("may be too technical" in text)
        assertTrue(omissions(out).isEmpty())
    }


    @Test
    fun `citation backlink carets are removed from kept notes`() {
        val out = process(
            """
            <h2 id="Notes">Notes</h2>
            <ol class="references"><li id="cite_note-1"><span class="mw-cite-backlink"><b><a href="#cite_ref-1">^</a></b></span> <span class="reference-text">A real note.</span></li></ol>
            """.trimIndent(),
        )
        val text = flatText(out)
        assertFalse("^" in text, "the backlink caret is citation chrome")
        assertTrue("A real note." in text)
    }

    @Test
    fun `coordinates print once, in the form the page shows`() {
        val out = process(
            """<p><span class="geo-inline"><span class="geo-default"><span class="geo-dms"><span class="latitude">37°49′11″N</span> <span class="longitude">122°28′43″W</span></span></span><span class="geo-multi-punct">&#xfeff; / &#xfeff;</span><span class="geo-nondefault"><span class="geo-dec">37.81972°N 122.47861°W</span></span></span></p>""",
        )
        val text = flatText(out)
        assertTrue("37°49′11″N" in text)
        assertFalse("37.81972" in text, "the hidden decimal copy must not print")
        assertFalse("/" in text)
    }

    @Test
    fun `composite notes-and-references headings drop`() {
        for (id in listOf(
            "Notes_and_references", "References_and_notes", "Notes_and_citations",
            "Citations_and_notes", "Notes_and_sources", "Sources_and_notes",
        )) {
            val html = """
                <h2 id="Body">Body</h2>
                <p>Kept.</p>
                <h2 id="$id">$id</h2>
                <p>Dropped.</p>
            """.trimIndent()
            val text = flatText(process(html))
            assertFalse("Dropped" in text, "$id is mostly citation apparatus and must drop")
            assertTrue("Kept" in text, "$id must not take the body with it")
        }
    }

    @Test
    fun `citation and bibliography sections drop`() {
        for (id in listOf("Citations", "General_and_cited_sources", "Works_cited")) {
            val html = """
                <h2 id="Body">Body</h2>
                <p>Kept.</p>
                <h2 id="$id">$id</h2>
                <p>Dropped.</p>
            """.trimIndent()
            val text = flatText(process(html))
            assertFalse("Dropped" in text, "$id is citation apparatus and must drop")
            assertTrue("Kept" in text, "$id must not take the body with it")
        }
    }

    @Test
    fun `a bare Sources section is kept`() {
        // enwiki uses "Sources" both as citation apparatus and as a genuine
        // content heading — Nile#Sources is prose about the river's
        // headwaters. The id cannot tell the two apart, so Sources stays out
        // of APPENDIX_IDS: rendering apparatus is recoverable noise, deleting
        // content is not.
        val html = """
            <h2 id="Sources">Sources</h2>
            <p>The White Nile rises at Lake Victoria.</p>
        """.trimIndent()
        val text = flatText(process(html))
        assertTrue("Lake Victoria" in text, "a Sources section can be article content and must render")
    }

    @Test
    fun `a Bibliography section is kept`() {
        // On biographies, "Bibliography" is the works-list section — the
        // subject's own books (George Orwell's lists his novels), not
        // citation apparatus. Same ambiguity rule as Sources: an id that
        // can name content stays out of APPENDIX_IDS.
        val html = """
            <h2 id="Bibliography">Bibliography</h2>
            <p>Animal Farm, published 1945.</p>
        """.trimIndent()
        val text = flatText(process(html))
        assertTrue("Animal Farm" in text, "a Bibliography section can be the subject's works and must render")
    }

    @Test
    fun `appendix drop survives MediaWiki's numeric id de-duplication`() {
        // MediaWiki suffixes a repeated heading id with _2, _3 …
        val html = """
            <h2 id="Body">Body</h2>
            <p>Kept.</p>
            <h2 id="References_2">References</h2>
            <p>Dropped.</p>
        """.trimIndent()
        val text = flatText(process(html))
        assertFalse("Dropped" in text, "a _2-suffixed appendix heading must still drop its section")
        assertTrue("Kept" in text, "the body section must survive the canonicalisation")
    }

    @Test
    fun `numeric id de-duplication also strips on the legacy headline span`() {
        // Same MediaWiki _2/_3… de-duplication, but on the legacy
        // <span class="mw-headline"> shape rather than a bare h2 id.
        val html = """
            <h2 id="Body">Body</h2>
            <p>Kept.</p>
            <h2><span class="mw-headline" id="References_2">References</span></h2>
            <p>Dropped.</p>
        """.trimIndent()
        val text = flatText(process(html))
        assertFalse("Dropped" in text, "a _2-suffixed legacy headline id must still drop its section")
        assertTrue("Kept" in text, "the body section must survive the canonicalisation")
    }

    @Test
    fun `numeric suffix stripping does not drop a real section ending in a number`() {
        val html = """
            <h2 id="Season_2">Season 2</h2>
            <p>Kept.</p>
        """.trimIndent()
        assertTrue("Kept" in flatText(process(html)), "Season_2 strips to Season, not an appendix id")
    }

    @Test
    fun `explanatory note sections survive`() {
        // Both {{efn}} notes and {{reflist}} citations render as ol.references,
        // so only the heading text distinguishes them — and these are content.
        for (id in listOf("Notes", "Explanatory_notes")) {
            val html = """
                <h2 id="$id">$id</h2>
                <p>Explanatory prose.</p>
            """.trimIndent()
            assertTrue(
                "Explanatory prose" in flatText(process(html)),
                "$id holds author-written prose and must NOT be dropped",
            )
        }
    }
}
