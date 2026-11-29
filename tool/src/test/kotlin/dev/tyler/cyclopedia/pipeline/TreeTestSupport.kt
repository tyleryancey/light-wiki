package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlTree

/** Shared helpers for pipeline tests. All walkers are iterative (sharp edge: no recursion over untrusted trees). */
object TreeTestSupport {

    fun process(html: String): HtmlNode.Element = ArticlePipeline.process(HtmlTree.parse(html))

    /** All text content, in document order, concatenated. */
    fun flatText(root: HtmlNode): String {
        val sb = StringBuilder()
        val stack = ArrayDeque<HtmlNode>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is HtmlNode.TextNode -> sb.append(n.text)
                is HtmlNode.Element -> for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
        }
        return sb.toString()
    }

    /** Every element in document order. */
    fun allElements(root: HtmlNode): List<HtmlNode.Element> {
        val out = ArrayList<HtmlNode.Element>()
        val stack = ArrayDeque<HtmlNode>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is HtmlNode.TextNode -> {}
                is HtmlNode.Element -> {
                    out.add(n)
                    for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
                }
            }
        }
        return out
    }

    fun elementsNamed(root: HtmlNode, name: String): List<HtmlNode.Element> =
        allElements(root).filter { it.name == name }

    /** A test-resource fixture as text; fails loudly when missing. */
    fun fixture(path: String): String =
        checkNotNull(javaClass.getResourceAsStream(path)) { "fixture missing: $path" }
            .bufferedReader().readText()

    /** Every harvested article fixture, by slug (see fixtures/README.md). */
    val ARTICLE_FIXTURES = listOf(
        "caffeine",
        "fourier-transform",
        "gettysburg-address",
        "great-wave-kanagawa",
        "list-countries-population-un",
        "list-presidents-us",
        "marie-curie",
        "mary-anning",
        "mercury-disambiguation",
        "mercury-element",
        "outline-of-chemistry",
        "vestmanna",
    )

    fun articleFixture(slug: String): String = fixture("/fixtures/articles/$slug.html")
}
