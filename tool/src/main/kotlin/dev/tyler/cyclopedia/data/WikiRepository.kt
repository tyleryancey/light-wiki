package dev.tyler.cyclopedia.data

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
 */
class WikiRepository(private val api: WikiApi) {

    private val searchCache = LruCache<String, List<SearchResult>>(32)
    private val disambigCache = LruCache<String, List<DisambiguationSection>>(64)
    private val disambigFlagCache = LruCache<String, Boolean>(64)
    private val articleCache = LruCache<String, ArticleDocument>(16)

    suspend fun search(query: String): List<SearchResult> {
        val key = query.trim()
        searchCache.get(key)?.let { return it }
        val hits = api.search(key).query?.search
            ?: apiError() // MediaWiki errors arrive as 200 + {"error":...} with no query key
        val results = hits.map { SearchResult(it.title, stripSnippetHtml(it.snippet)) }
        searchCache.put(key, results)
        return results
    }

    suspend fun isDisambiguation(title: String): Boolean {
        disambigFlagCache.get(title)?.let { return it }
        val pages = api.pageProps(title).query?.pages ?: apiError()
        val flag = pages.firstOrNull()?.isDisambiguation == true
        disambigFlagCache.put(title, flag)
        return flag
    }

    suspend fun disambigSections(title: String): List<DisambiguationSection> {
        disambigCache.get(title)?.let { return it }
        val html = fetchParseText(title)
        val sections = withContext(Dispatchers.Default) {
            DisambigParser.parse(HtmlTree.parse(html))
        }
        disambigCache.put(title, sections)
        return sections
    }

    suspend fun article(title: String): ArticleDocument {
        articleCache.get(title)?.let { return it }
        val html = fetchParseText(title)
        val doc = withContext(Dispatchers.Default) {
            ArticleDocument.from(ArticlePipeline.process(HtmlTree.parse(html)))
        }
        articleCache.put(title, doc)
        return doc
    }

    private suspend fun fetchParseText(title: String): String =
        api.parseArticle(title).parse?.text ?: apiError()

    /**
     * A 2xx response whose expected payload key is absent is a MediaWiki
     * error envelope (e.g. search-backend timeout, `missingtitle`). Throwing
     * keeps it out of every cache and routes it to Error+Retry — never a
     * silent, sticky empty result (M4 review finding 1).
     */
    private fun apiError(): Nothing =
        throw IOException("Wikipedia returned an error response")
}
