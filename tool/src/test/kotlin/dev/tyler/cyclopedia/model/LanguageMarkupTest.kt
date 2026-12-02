package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import dev.tyler.cyclopedia.pipeline.DisambigParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Each wiki's own markup for pointer notes, navigation boxes and chrome, in
 * the shapes measured on 2026-11-29 (`lang/Markup.kt`). The snippets are cut
 * down from the live pages named in each test.
 */
class LanguageMarkupTest {

    private fun lang(code: String) = WikiLanguage.byCode(code)!!

    private fun doc(code: String, body: String): ArticleDocument {
        val language = lang(code)
        val html = """<div class="mw-parser-output">$body</div>"""
        return ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(html), language), Strings.of(language))
    }

    private fun hatnotes(d: ArticleDocument) = d.blocks.filterIsInstance<Block.Hatnote>()

    private fun links(h: Block.Hatnote) = h.spans.mapNotNull { it.link }

    private fun text(d: ArticleDocument) = d.blocks.joinToString("\n") { b ->
        when (b) {
            is Block.Paragraph -> b.spans.joinToString("") { it.text }
            is Block.Hatnote -> b.spans.joinToString("") { it.text }
            is Block.Omission -> b.lines(Strings.EN).joinToString(" ")
            else -> b.toString()
        }
    }

    @Test
    fun `de main-article and see-also notes link (Albert Einstein, Merkur)`() {
        val d = doc(
            "de",
            """<div class="hauptartikel">→ Hauptartikel: <a href="/wiki/Liste_der_Merkurkrater" title="Liste der Merkurkrater">Liste der Merkurkrater</a></div>
               <div class="sieheauch">Siehe auch: <a href="/wiki/Wasservorkommen_im_Universum" title="Wasservorkommen im Universum">Wasservorkommen im Universum</a></div>""",
        )
        assertEquals(listOf(listOf("Liste der Merkurkrater"), listOf("Wasservorkommen im Universum")), hatnotes(d).map(::links))
    }

    @Test
    fun `de redirect and disambiguation boxes link, its seals and spoken-article box do not show`() {
        val d = doc(
            "de",
            """<div class="hintergrundfarbe1 rahmenfarbe1 navigation-not-searchable noprint vorlage-weiterleitungshinweis">Einstein ist eine Weiterleitung auf diesen Artikel. Siehe <a href="/wiki/Einstein_(Begriffskl%C3%A4rung)" class="mw-disambig" title="Einstein (Begriffsklärung)">Einstein (Begriffsklärung)</a>.</div>
               <div class="hintergrundfarbe1 rahmenfarbe1 navigation-not-searchable noprint"><div style="display: table-cell"><img src="//thumb.wikimedia.org/x/Disambig-dark.svg.png" alt="" width="25" height="19"></div><div style="display: table-cell"><div role="navigation">Der Titel dieses Artikels ist mehrdeutig. Weitere Bedeutungen sind unter <a href="/wiki/Paris_(Begriffskl%C3%A4rung)" title="Paris (Begriffsklärung)">Paris (Begriffsklärung)</a> aufgeführt.</div></div></div>
               <p>Paris ist die Hauptstadt Frankreichs.</p>
               <div class="hintergrundfarbe1 rahmenfarbe1 navigation-not-searchable noprint">Dieser Artikel wurde am 10. März 2006 in die Liste der lesenswerten Artikel aufgenommen.</div>""",
        )
        assertEquals(listOf(listOf("Einstein (Begriffsklärung)"), listOf("Paris (Begriffsklärung)")), hatnotes(d).map(::links))
        assertTrue("lesenswerten" !in text(d), "the reading-list seal is chrome")
    }

    @Test
    fun `de authority control is dropped, its navigation bar noted`() {
        val d = doc(
            "de",
            """<p>Text.</p>
               <div class="hintergrundfarbe1 rahmenfarbe1 navigation-not-searchable normdaten-typ-p">Normdaten (Person): GND: 118529579</div>
               <div class="navileiste">Planeten des Sonnensystems: Merkur · Venus</div>""",
        )
        assertTrue("GND" !in text(d), "Normdaten are chrome")
        assertEquals(
            listOf("Eine Navigationsleiste wird hier nicht angezeigt."),
            d.blocks.filterIsInstance<Block.Omission>().single().lines(Strings.of(lang("de"))),
        )
    }

    @Test
    fun `fr detailed-article banner links, its quality label does not show (Albert Einstein, Mercure)`() {
        val d = doc(
            "fr",
            """<div class="bandeau-container bandeau-entete-label metadata homonymie hatnote">Vous lisez un « article de qualité ».</div>
               <div class="bandeau-container metadata bandeau-section bandeau-niveau-information">Article détaillé : <a href="/wiki/Annus_mirabilis" title="Annus mirabilis">Annus mirabilis</a>.</div>""",
        )
        assertEquals(listOf(listOf("Annus mirabilis")), hatnotes(d).map(::links))
        assertTrue("qualité" !in text(d))
    }

    @Test
    fun `fr bracket superscripts do not outlive the reference they wrap`() {
        val d = doc("fr", """<p>(0,387 098<sup>[</sup><sup class="reference"><a href="#cite_note-1">[1]</a></sup><sup>]</sup> au)</p>""")
        assertEquals("(0,387 098 au)", text(d))
    }

    @Test
    fun `fr div infobox becomes a card after the lead`() {
        val d = doc(
            "fr",
            """<div class="infobox&#95;v3 infobox infobox--frwiki noarchive">
                 <div class="entete icon defaut"><div>Albert Einstein</div></div>
                 <table><caption class="hidden">Données clés</caption><tbody>
                   <tr><th scope="row">Naissance</th><td>14 mars 1879</td></tr>
                   <tr><th scope="row">Décès</th><td>18 avril 1955</td></tr>
                 </tbody></table>
               </div>
               <p>Albert Einstein est un physicien.</p>""",
        )
        assertTrue(d.blocks[0] is Block.Paragraph, "the lead comes first")
        val card = d.blocks[1] as Block.InfoboxCard
        assertEquals("Albert Einstein", card.title)
        assertEquals(listOf("Naissance" to "14 mars 1879", "Décès" to "18 avril 1955"), card.rows.map { it.label to it.value })
    }

    @Test
    fun `fi, pl, es and da pointer notes link`() {
        assertEquals(
            listOf("Mercurius"),
            links(hatnotes(doc("fi", """<div class="article-about-box noprint">Tämä artikkeli käsittelee planeettaa. Roomalaisesta jumaluudesta katso <a href="/wiki/Mercurius" title="Mercurius">Mercurius</a>.</div>""")).single()),
        )
        assertEquals(
            listOf("Mariner 10"),
            links(hatnotes(doc("pl", """<div class="mainarticle noprint relarticle">Osobny artykuł: <a href="/wiki/Mariner_10" title="Mariner 10">Mariner 10</a>.</div>""")).single()),
        )
        assertEquals(
            listOf("Merkury (ujednoznacznienie)"),
            links(hatnotes(doc("pl", """<div class="disambig navigation-not-searchable noexcerpt noprint">Ten artykuł dotyczy planety. Zobacz też: <a href="/wiki/Wikipedia:Strona_ujednoznaczniaj%C4%85ca" title="Wikipedia:Strona ujednoznaczniająca">ujednoznacznienie</a> <a href="/wiki/Merkury_(ujednoznacznienie)" class="mw-disambig" title="Merkury (ujednoznacznienie)">inne znaczenia</a>.</div>""")).single()),
        )
        assertEquals(
            listOf("Efecto fotoeléctrico"),
            links(hatnotes(doc("es", """<div class="AP noprint rellink">Artículo principal: <a href="/wiki/Efecto_fotoel%C3%A9ctrico" title="Efecto fotoeléctrico">Efecto fotoeléctrico</a></div>""")).single()),
        )
        assertEquals(
            listOf("Mariner 10"),
            links(hatnotes(doc("da", """<div class="detail">Hovedartikel: <a href="/wiki/Mariner_10" title="Mariner 10">Mariner 10</a>.</div>""")).single()),
        )
    }

    @Test
    fun `da's indented disambiguation line is a pointer note, an ordinary definition list is not (Paris)`() {
        val d = doc(
            "da",
            """<dl><dd><span typeof="mw:File"><span><img src="//thumb.wikimedia.org/x/20px-Disambig_bordered_fade.svg.png" width="19" height="15"></span></span><i> For alternative betydninger, se <a href="/wiki/Paris_(flertydig)" class="mw-disambig" title="Paris (flertydig)">Paris (flertydig)</a>.</i></dd></dl>
               <dl><dd>En almindelig indrykket linje.</dd></dl>""",
        )
        assertEquals(listOf(listOf("Paris (flertydig)")), hatnotes(d).map(::links))
        assertTrue("En almindelig indrykket linje." in text(d))
    }

    @Test
    fun `a wiki's own pointer-note class means nothing on another wiki`() {
        val d = doc("en", """<div class="detail">Detail: <a href="/wiki/Mariner_10" title="Mariner 10">Mariner 10</a>.</div>""")
        assertTrue(hatnotes(d).isEmpty(), "\"detail\" is a da class only")
    }

    @Test
    fun `a link into the wiki's own non-article namespace stays plain text`() {
        val h = hatnotes(
            doc("de", """<div class="hauptartikel">Siehe <a href="/wiki/Datei:Merkur.jpg" title="Datei:Merkur.jpg">Datei</a> und <a href="/wiki/Kategorie:Planet" title="Kategorie:Planet">Kategorie</a> und <a href="/wiki/Merkur" title="Merkur">Merkur</a>.</div>"""),
        ).single()
        assertEquals(listOf("Merkur"), links(h))
    }

    @Test
    fun `a namespace with an accent is matched in its percent-encoded href`() {
        // MediaWiki writes non-ASCII namespace names percent-encoded: /wiki/Cat%C3%A9gorie:…
        val fr = hatnotes(
            doc("fr", """<div class="hatnote">Voir <a href="/wiki/Cat%C3%A9gorie:Plan%C3%A8te" title="Catégorie:Planète">la catégorie</a>, <a href="/wiki/Mod%C3%A8le:Infobox_Plan%C3%A8te" title="Modèle:Infobox Planète">le modèle</a> et <a href="/wiki/Mercure_(plan%C3%A8te)" title="Mercure (planète)">Mercure</a>.</div>"""),
        ).single()
        assertEquals(listOf("Mercure (planète)"), links(fr))
        val pt = hatnotes(
            doc("pt", """<div class="hatnote">Ver <a href="/wiki/Usu%C3%A1rio:Exemplo" title="Usuário:Exemplo">usuário</a>, <a href="/wiki/Usu%C3%A1rio_Discuss%C3%A3o:Exemplo" title="Usuário Discussão:Exemplo">discussão</a> e <a href="/wiki/Merc%C3%BArio_(planeta)" title="Mercúrio (planeta)">Mercúrio</a>.</div>"""),
        ).single()
        assertEquals(listOf("Mercúrio (planeta)"), links(pt))
    }

    @Test
    fun `a chooser entry into an accented namespace is not an entry`() {
        val html = """<div class="mw-parser-output"><ul>""" +
            """<li><a href="/wiki/Cat%C3%A9gorie:Homonymie" title="Catégorie:Homonymie">Catégorie:Homonymie</a></li>""" +
            """<li><a href="/wiki/Mercure_(plan%C3%A8te)" title="Mercure (planète)">Mercure</a>, planète</li>""" +
            "</ul></div>"
        val entries = DisambigParser.parse(HtmlTree.parse(html), lang("fr")).flatMap { it.entries }
        assertEquals(listOf("Mercure (planète)"), entries.map { it.title })
    }

    @Test
    fun `NavFrame is a navigation box on fi and collapsible content elsewhere`() {
        val frame = """<div class="NavFrame"><div class="NavHead">Ausklappen</div><div class="NavContent"><p>Inhalt bleibt.</p></div></div>"""
        val de = doc("de", "<p>Text.</p>$frame")
        assertTrue("Inhalt bleibt." in text(de), "de keeps a NavFrame's content")
        assertTrue(de.blocks.none { it is Block.Omission }, "and writes no navigation-box note")
        val fi = doc("fi", "<p>Teksti.</p>$frame")
        assertTrue("Inhalt bleibt." !in text(fi), "fi's NavFrame is a navigation box")
        assertEquals(OmissionKind.NAVBOX, fi.blocks.filterIsInstance<Block.Omission>().single().items.single().kind)
    }

    @Test
    fun `a formula with nothing to read is read as the word for one in the page's language`() {
        val d = doc("de", """<p>Vorher.</p><math display="block"><mrow><mspace width="1em"></mspace></mrow></math>""")
        val equation = d.blocks.filterIsInstance<Block.Equation>().single()
        assertEquals(Strings.of(lang("de")).equation, equation.formula.text)
    }

    @Test
    fun `nl and de sister-project boxes are noted as boxes of links`() {
        for ((code, box) in listOf(
            "nl" to """<div class="interProject-groot interProjectTemplate toccolours">Zie de categorie Paris van Wikimedia Commons.</div>""",
            "de" to """<div class="sisterproject">Wikisource: Texte zur Relativitätstheorie</div>""",
        )) {
            val d = doc(code, "<p>Tekst.</p>$box")
            assertTrue("Commons" !in text(d) && "Wikisource" !in text(d), code)
            assertEquals(OmissionKind.LINKS, d.blocks.filterIsInstance<Block.Omission>().single().items.single().kind, code)
        }
    }

    @Test
    fun `an excerpt's edit link is chrome on every wiki`() {
        val d = doc(
            "es",
            """<div class="dablink excerpt-hat">Esta sección es un extracto de <a href="/wiki/Atm%C3%B3sfera_de_Mercurio" title="Atmósfera de Mercurio">Atmósfera de Mercurio</a>.<span class="mw-editsection-like plainlinks"><span class="mw-editsection-bracket">[</span><a class="external text" href="https://es.wikipedia.org/w/index.php?action=edit">editar</a><span class="mw-editsection-bracket">]</span></span></div>""",
        )
        val h = hatnotes(d).single()
        assertEquals("Esta sección es un extracto de Atmósfera de Mercurio.", h.spans.joinToString("") { it.text })
        assertNull(h.spans.firstOrNull { "editar" in it.text })
    }

    @Test
    fun `notes the extractor writes are in the reading language`() {
        val d = doc("de", """<div class="mw-heading mw-heading2"><h2 id="Weblinks">Weblinks</h2></div><ul><li>x</li></ul>""")
        assertEquals(
            listOf("Der Abschnitt „Weblinks“ wird hier nicht angezeigt."),
            d.blocks.filterIsInstance<Block.Omission>().single().lines(Strings.of(lang("de"))),
        )
    }
}
