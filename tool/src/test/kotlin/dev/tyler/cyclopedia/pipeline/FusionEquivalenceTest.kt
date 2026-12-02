package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.TreeTestSupport.ARTICLE_FIXTURES
import dev.tyler.cyclopedia.pipeline.TreeTestSupport.articleFixture
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * process() runs passes 2-4 fused into one rebuild; the sequential pass
 * functions remain in ArticlePipeline as the executable specification of
 * the donor pass order. This gate holds the two equal on every harvested
 * article, so the fusion can never silently drift from the specification.
 */
class FusionEquivalenceTest {

    @Test
    fun `fused local passes equal the sequential composition on every fixture`() {
        for (slug in ARTICLE_FIXTURES) {
            val dropped = ArticlePipeline.dropAppendixSections(
                HtmlTree.parse(articleFixture(slug)),
            )
            assertEquals(
                ArticlePipeline.stripClutter(
                    ArticlePipeline.fixImages(ArticlePipeline.stripLinks(dropped)),
                ),
                ArticlePipeline.fusedLocalPasses(dropped),
                "$slug: fused pipeline diverged from the sequential passes",
            )
        }
    }

    /** Shapes no fixture holds, around the hatnote-links branch. */
    @Test
    fun `fused local passes equal the sequential composition on hatnote edge cases`() {
        val cases = listOf(
            """<video class="hatnote" poster="//upload.wikimedia.org/x.jpg?utm_source=a"><source src="//upload.wikimedia.org/x.webm?utm_source=a"></video>""",
            """<div class="navbox"><div class="hatnote">See <a href="/wiki/A" title="A">A</a></div></div>""",
            """<div class="hatnote">See <div class="navbox">x</div><sup class="reference">[1]</sup><a href="/wiki/A" title="A">A <a href="/wiki/B" title="B">B</a></a></div>""",
            """<a href="/wiki/A"><div class="hatnote"><a href="/wiki/B" title="B">B</a></div></a>""",
            """<div class="hatnote"><noscript><img src="//upload.wikimedia.org/i.png"></noscript><div class="hatnote"><a href="/wiki/C" title="C">C</a></div></div>""",
        )
        for (html in cases) {
            val tree = HtmlTree.parse(html)
            assertEquals(
                ArticlePipeline.stripClutter(ArticlePipeline.fixImages(ArticlePipeline.stripLinks(tree))),
                ArticlePipeline.fusedLocalPasses(tree),
                "fused pipeline diverged on: $html",
            )
        }
    }
}
