package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.parser.HtmlNode.Element
import java.net.URLDecoder

/**
 * Which `<a>` elements point at an existing Wikipedia article, and which
 * article. Shared by the disambiguation chooser and the hatnote links — the
 * only two places the reader follows a link.
 */
internal object WikiLinks {

    private val NON_ARTICLE_NAMESPACES = setOf(
        "File", "Image", "Media", "Wikipedia", "WP", "Help",
        "Category", "Template", "Special", "Portal", "Talk", "User",
        "User_talk", "Wikipedia_talk", "Template_talk", "Category_talk",
        "MediaWiki", "MediaWiki_talk", "Module", "Draft", "TimedText", "Event", "Gadget", "Gadget_definition",
    )

    /** True for a link to an article on this wiki: not another wiki, a missing page, or a non-article namespace. */
    fun isArticleLink(a: Element): Boolean = articlePath(a) != null

    /** The article [a] opens — its `title`, or the address decoded — or null when it opens no article. */
    fun target(a: Element): String? {
        val path = articlePath(a) ?: return null
        val title = a.attrs["title"]?.trim()?.takeIf { it.isNotEmpty() } ?: decode(path)
        return title.takeIf { it.isNotBlank() }
    }

    /** `/wiki/<path>#…` → `<path>`, or null for anything that is not an article. */
    private fun articlePath(a: Element): String? {
        val classes = a.classes
        if ("extiw" in classes || "new" in classes) return null
        val href = a.attrs["href"] ?: return null
        if (!href.startsWith("/wiki/")) return null
        val path = href.removePrefix("/wiki/").substringBefore('#')
        if (path.isEmpty()) return null
        val colon = path.indexOf(':')
        if (colon >= 0) {
            val namespace = path.substring(0, colon)
            if (namespace in NON_ARTICLE_NAMESPACES || namespace.endsWith("_talk")) return null
        }
        return path
    }

    /** Percent-decoded, underscores as spaces; a literal `+` stays a plus. */
    private fun decode(path: String): String {
        val decoded = try {
            URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            path // a malformed escape: the address as written
        }
        return decoded.replace('_', ' ').trim()
    }
}
