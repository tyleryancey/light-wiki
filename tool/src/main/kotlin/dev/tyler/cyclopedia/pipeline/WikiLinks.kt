package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.lang.Namespaces
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import java.net.URLDecoder

/**
 * Which `<a>` elements point at an existing Wikipedia article, and which
 * article. Shared by the disambiguation chooser and the hatnote links — the
 * only two places the reader follows a link.
 */
internal object WikiLinks {

    /** True for a link to an article on this wiki: not another wiki, a missing page, or a non-article namespace. */
    fun isArticleLink(a: Element, language: WikiLanguage = WikiLanguage.EN): Boolean = articlePath(a, language) != null

    /** The article [a] opens — its `title`, or the address decoded — or null when it opens no article. */
    fun target(a: Element, language: WikiLanguage = WikiLanguage.EN): String? {
        val path = articlePath(a, language) ?: return null
        val title = a.attrs["title"]?.trim()?.takeIf { it.isNotEmpty() } ?: decode(path)
        return title.takeIf { it.isNotBlank() }
    }

    /** `/wiki/<path>#…` → `<path>`, or null for anything that is not an article. */
    private fun articlePath(a: Element, language: WikiLanguage): String? {
        val classes = a.classes
        if ("extiw" in classes || "new" in classes) return null
        val href = a.attrs["href"] ?: return null
        if (!href.startsWith("/wiki/")) return null
        val path = href.removePrefix("/wiki/").substringBefore('#')
        if (path.isEmpty()) return null
        val colon = path.indexOf(':')
        if (colon >= 0) {
            // MediaWiki percent-encodes non-ASCII names (/wiki/Cat%C3%A9gorie:…),
            // and the namespace table holds them as written, underscores kept.
            val namespace = percentDecode(path.substring(0, colon))
            if (namespace in Namespaces.nonArticle(language) || namespace.endsWith("_talk")) return null
        }
        return path
    }

    /** Percent-decoded, underscores as spaces; a literal `+` stays a plus. */
    private fun decode(path: String): String = percentDecode(path).replace('_', ' ').trim()

    private fun percentDecode(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), Charsets.UTF_8)
    } catch (_: IllegalArgumentException) {
        s // a malformed escape: the address as written
    }
}
