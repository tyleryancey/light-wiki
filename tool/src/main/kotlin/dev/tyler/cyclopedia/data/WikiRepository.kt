package dev.tyler.cyclopedia.data

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.model.ArticleDocument
import dev.tyler.cyclopedia.parser.HtmlTree
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import dev.tyler.cyclopedia.pipeline.DisambigParser
import dev.tyler.cyclopedia.pipeline.DisambiguationSection
import dev.tyler.cyclopedia.pipeline.stripSnippetHtml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** One row of the search-results list. */
data class SearchResult(val title: String, val snippet: String)

/**
 * Suspend facade over [WikiApi] with bounded in-memory caches (process-scoped,
 * nothing persisted). Caches hold *parsed models*, never raw HTML. Parsing
 * runs on [kotlinx.coroutines.Dispatchers.Default], off the main thread.
 * Every entry is keyed by its wiki as well: "Mercury" on de is a different
 * page from "Mercury" on en.
 */
class WikiRepository(private val api: WikiApi) {

    private val searchCache = LruCache<Pair<String, String>, List<SearchResult>>(32)
    private val disambigCache = LruCache<Pair<String, String>, List<DisambiguationSection>>(64)
    private val disambigFlagCache = LruCache<Pair<String, String>, Boolean>(64)
    private val articleCache = LruCache<Pair<String, String>, ArticleDocument>(16)

    suspend fun search(language: WikiLanguage, query: String): List<SearchResult> {
        val trimmed = query.trim()
        val key = language.code to trimmed
        searchCache.get(key)?.let { return it }
        val hits = api.search(language, trimmed).query?.search
            ?: apiError() // MediaWiki errors arrive as 200 + {"error":...} with no query key
        val results = hits.map { SearchResult(it.title, stripSnippetHtml(it.snippet)) }
        searchCache.put(key, results)
        return results
    }

    suspend fun isDisambiguation(language: WikiLanguage, title: String): Boolean {
        val key = language.code to title
        disambigFlagCache.get(key)?.let { return it }
        val pages = api.pageProps(language, title).query?.pages ?: apiError()
        val flag = pages.firstOrNull()?.isDisambiguation == true
        disambigFlagCache.put(key, flag)
        return flag
    }

    suspend fun disambigSections(language: WikiLanguage, title: String): List<DisambiguationSection> {
        val key = language.code to title
        disambigCache.get(key)?.let { return it }
        val html = fetchParseText(language, title)
        val sections = withContext(Dispatchers.Default) {
            DisambigParser.parse(HtmlTree.parse(html), language)
        }
        disambigCache.put(key, sections)
        return sections
    }

    suspend fun article(language: WikiLanguage, title: String): ArticleDocument {
        val key = language.code to title
        articleCache.get(key)?.let { return it }
        val html = fetchParseText(language, title)
        val doc = withContext(Dispatchers.Default) {
            ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(html), language), Strings.of(language))
        }
        articleCache.put(key, doc)
        return doc
    }

    private suspend fun fetchParseText(language: WikiLanguage, title: String): String =
        api.parseArticle(language, title).parse?.text ?: apiError()

    /**
     * A 2xx response whose expected payload key is absent is a MediaWiki
     * error envelope (e.g. search-backend timeout, `missingtitle`). Throwing
     * keeps it out of every cache and routes it to Error+Retry — never a
     * silent, sticky empty result (M4 review finding 1).
     */
    private fun apiError(): Nothing =
        throw IOException("Wikipedia returned an error response")
}
