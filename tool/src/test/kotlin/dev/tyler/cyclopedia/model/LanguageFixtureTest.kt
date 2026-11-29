package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import dev.tyler.cyclopedia.pipeline.TreeTestSupport.articleFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Whole live pages from three other editions (fixtures README, "other language editions"). */
class LanguageFixtureTest {

    private fun lang(code: String) = WikiLanguage.byCode(code)!!

    private fun doc(code: String, slug: String): ArticleDocument {
        val language = lang(code)
        return ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(articleFixture(slug)), language), Strings.of(language))
    }

    private fun allText(d: ArticleDocument): String = d.blocks.joinToString("\n") { b ->
        when (b) {
            is Block.Paragraph -> b.spans.joinToString("") { it.text }
            is Block.Hatnote -> b.spans.joinToString("") { it.text }
            is Block.ListBlock -> b.items.joinToString("\n") { i -> i.spans.joinToString("") { it.text } }
            is Block.Table -> b.rows.joinToString("\n") { r -> r.joinToString(" | ") { it.text } }
            else -> ""
        }
    }

    private fun hatnoteLinks(d: ArticleDocument) =
        d.blocks.filterIsInstance<Block.Hatnote>().flatMap { h -> h.spans.mapNotNull { it.link } }

    @Test
    fun `de Albert Einstein - its redirect hint and main-article notes link, Normdaten do not show`() {
        val d = doc("de", "de-albert-einstein")
        assertTrue(d.blocks.first() is Block.Hatnote, "the redirect hint opens the article")
        val links = hatnoteLinks(d)
        assertTrue("Einstein (Begriffsklärung)" in links, "links: $links")
        assertTrue("Geschichte der speziellen Relativitätstheorie" in links, "links: $links")
        val text = allText(d)
        for (chrome in listOf("Normdaten", "GND", "Audiodatei", "lesenswerten Artikel")) {
            assertTrue(chrome !in text, "chrome leaked: $chrome")
        }
    }

    @Test
    fun `fr Albert Einstein - the div infobox follows the lead, the detailed-article banners link`() {
        val d = doc("fr", "fr-albert-einstein")
        val firstText = d.blocks.indexOfFirst { it is Block.Paragraph }
        val card = d.blocks[firstText + 1] as Block.InfoboxCard
        assertEquals("Albert Einstein", card.title)
        assertTrue(card.rows.any { it.label == "Naissance" }, "rows: ${card.rows.map { it.label }}")
        assertTrue("Annus mirabilis d'Albert Einstein" in hatnoteLinks(d))
        val text = allText(d)
        assertTrue("Vous lisez" !in text, "the quality label is chrome")
        assertTrue("Données clés" !in text, "a hidden caption stays hidden")
    }

    @Test
    fun `da Paris - the indented disambiguation line is a linked pointer note`() {
        val d = doc("da", "da-paris")
        val first = d.blocks.first() as Block.Hatnote
        assertEquals(listOf("Paris (flertydig)"), first.spans.mapNotNull { it.link })
        assertTrue(hatnoteLinks(d).size >= 3, "Hovedartikel / Uddybende artikel notes link too")
    }

    @Test
    fun `fused passes equal the sequential ones on every language fixture, in its language`() {
        for ((code, slug) in listOf("de" to "de-albert-einstein", "fr" to "fr-albert-einstein", "da" to "da-paris")) {
            val language = lang(code)
            val dropped = ArticlePipeline.dropAppendixSections(HtmlTree.parse(articleFixture(slug)), language)
            assertEquals(
                ArticlePipeline.stripClutter(ArticlePipeline.fixImages(ArticlePipeline.stripLinks(dropped, language)), language),
                ArticlePipeline.fusedLocalPasses(dropped, language),
                "$slug: fused pipeline diverged from the sequential passes",
            )
        }
    }
}
