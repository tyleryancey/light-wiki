package dev.tyler.cyclopedia.data

import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.lang.WikiLanguage.Companion.EN
import dev.tyler.cyclopedia.model.Block
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/** M4 data-layer tests: DTOs against real fixture JSON, host allowlist, repository caching. */
class WikiDataTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun fixture(name: String): String =
        javaClass.getResourceAsStream("/fixtures/api/$name")?.bufferedReader()?.readText()
            ?: fail("fixture missing: $name")

    // --- DTO decoding against captured API responses ---

    @Test
    fun `search response decodes twenty hits with titles and snippets`() {
        val response = json.decodeFromString<SearchResponse>(fixture("search-mercury.json"))
        val hits = response.query?.search ?: fail("no search results")
        assertEquals(20, hits.size)
        assertTrue(hits.any { it.title == "Mercury" })
        assertTrue(hits.all { it.title.isNotBlank() })
        assertTrue(hits.any { it.snippet.isNotBlank() })
    }

    @Test
    fun `pageprops response detects disambiguation flag both ways`() {
        val disambig = json.decodeFromString<PagepropsResponse>(fixture("pageprops-mercury.json"))
        assertTrue(disambig.query?.pages?.single()?.isDisambiguation == true, "Mercury is a disambig page")

        val article = json.decodeFromString<PagepropsResponse>(fixture("pageprops-mercury-element.json"))
        assertFalse(article.query?.pages?.single()?.isDisambiguation == true, "Mercury (element) is not")
    }

    @Test
    fun `parse response decodes title and html text`() {
        val response = json.decodeFromString<ParseResponse>(fixture("parse-stub.json"))
        val parse = response.parse ?: fail("no parse payload")
        assertEquals("Vestmanna", parse.title)
        assertTrue(parse.text.startsWith("<div"), "text is the HTML body string")
        assertTrue(parse.text.length > 10_000)
    }

    // --- Host allowlist ---

    @Test
    fun `allowlist accepts exactly the two wikimedia hosts`() {
        WikiHosts.assertAllowed("https://en.wikipedia.org/w/api.php?action=query")
        WikiHosts.assertAllowed("https://upload.wikimedia.org/wikipedia/commons/x.jpg")
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://example.com/x") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://en.wikipedia.org.evil.com/x") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("http://en.wikipedia.org/insecure") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://en.wikipedia.org@evil.com/x") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://EN.WIKIPEDIA.ORG/x") }
    }

    @Test
    fun `allowlist admits the thumbnail and map hosts Wikipedia serves since autumn 2026`() {
        WikiHosts.assertAllowed("https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a5/X.jpg/500px-X.jpg")
        WikiHosts.assertAllowed("https://maps.wikimedia.org/img/osm-intl,13,37.8,-122.4,250x200.png?lang=en")
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://commons.wikimedia.org/wiki/File:X.jpg") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://thumb.wikimedia.org.evil.com/x.jpg") }
        assertFailsWith<IllegalArgumentException> { WikiHosts.assertAllowed("https://wikimedia.org/api/rest_v1/media/math/render/svg/abc") }
    }

    @Test
    fun `allowlist is the fourteen shipped wikis plus three Wikimedia media hosts, listed literally`() {
        // Literal on purpose: ALLOWED derives the wiki hosts from
        // WikiLanguage.ALL, and this pins what that derivation must produce.
        assertEquals(
            setOf(
                "en.wikipedia.org", "simple.wikipedia.org", "de.wikipedia.org", "fr.wikipedia.org",
                "sv.wikipedia.org", "nl.wikipedia.org", "es.wikipedia.org", "it.wikipedia.org",
                "pl.wikipedia.org", "pt.wikipedia.org", "ca.wikipedia.org", "id.wikipedia.org",
                "fi.wikipedia.org", "da.wikipedia.org",
                "upload.wikimedia.org", "thumb.wikimedia.org", "maps.wikimedia.org",
            ),
            WikiHosts.ALLOWED,
            "an enumerated set — never a *.wikipedia.org pattern",
        )
    }

    @Test
    fun `allowlist refuses every wiki the tool does not ship`() {
        for (host in listOf("ru.wikipedia.org", "ja.wikipedia.org", "tr.wikipedia.org", "www.wikipedia.org", "test.wikipedia.org", "wikipedia.org")) {
            assertFailsWith<IllegalArgumentException>(host) { WikiHosts.assertAllowed("https://$host/w/api.php") }
        }
        WikiHosts.assertAllowed("https://de.wikipedia.org/w/api.php?action=query")
        WikiHosts.assertAllowed("https://simple.wikipedia.org/w/api.php?action=query")
    }

    @Test
    fun `explicit port is refused`() {
        // Image src comes verbatim from page HTML, so the URL shape is
        // editor-controlled — the host check alone is not the whole claim.
        assertFailsWith<IllegalArgumentException> {
            WikiHosts.assertAllowed("https://upload.wikimedia.org:8080/wikipedia/commons/x.jpg")
        }
        assertFailsWith<IllegalArgumentException> {
            WikiHosts.assertAllowed("https://en.wikipedia.org:8443/w/api.php")
        }
        // The ordinary forms must still pass.
        WikiHosts.assertAllowed("https://en.wikipedia.org/w/api.php?action=query")
        WikiHosts.assertAllowed("https://upload.wikimedia.org/wikipedia/commons/x.jpg")
    }

    // --- Repository over a fake api ---

    private class FakeApi : WikiApi {
        var searchCalls = 0
        var propsCalls = 0
        var parseCalls = 0
        var parseText = "<div class=\"mw-parser-output\"><p>Hello <b>world</b>.</p></div>"
        var disambigFlag = false

        override suspend fun search(language: WikiLanguage, query: String): SearchResponse {
            searchCalls++
            return SearchResponse(
                SearchQuery(
                    listOf(
                        SearchHit("Mercury", "liquid <span class=\"searchmatch\">metal</span> at room"),
                    ),
                ),
            )
        }

        override suspend fun pageProps(language: WikiLanguage, title: String): PagepropsResponse {
            propsCalls++
            val props = if (disambigFlag) mapOf("disambiguation" to "") else null
            return PagepropsResponse(PagesQuery(listOf(PageInfo(title, props))))
        }

        override suspend fun parseArticle(language: WikiLanguage, title: String): ParseResponse {
            parseCalls++
            return ParseResponse(ParsePayload(title, parseText))
        }
    }

    @Test
    fun `search strips snippet html and appends truncation ellipsis`() = runBlocking {
        val repo = WikiRepository(FakeApi())
        val results = repo.search(EN, "mercury")
        assertEquals(listOf(SearchResult("Mercury", "…liquid metal at room…")), results)
    }

    @Test
    fun `search results are cached per query`() = runBlocking {
        val api = FakeApi()
        val repo = WikiRepository(api)
        repo.search(EN, "mercury")
        repo.search(EN, "mercury")
        assertEquals(1, api.searchCalls, "second identical search served from cache")
        repo.search(EN, "tin")
        assertEquals(2, api.searchCalls)
    }

    @Test
    fun `isDisambiguation reflects pageprops polarity`() = runBlocking {
        val api = FakeApi()
        val repo = WikiRepository(api)
        assertFalse(repo.isDisambiguation(EN, "Mercury (element)"))
        api.disambigFlag = true
        assertTrue(repo.isDisambiguation(EN, "Mercury"))
    }

    @Test
    fun `isDisambiguation is cached per title`() = runBlocking {
        val api = FakeApi()
        val repo = WikiRepository(api)
        repo.isDisambiguation(EN, "Mercury")
        repo.isDisambiguation(EN, "Mercury")
        assertEquals(1, api.propsCalls, "second identical lookup served from cache")
        repo.isDisambiguation(EN, "Tin")
        assertEquals(2, api.propsCalls)
    }

    @Test
    fun `article parses through pipeline and extraction and is cached`() = runBlocking {
        val api = FakeApi()
        val repo = WikiRepository(api)
        val doc = repo.article(EN, "Anything")
        val para = doc.blocks.single() as Block.Paragraph
        assertEquals("Hello world.", para.spans.joinToString("") { it.text })
        repo.article(EN, "Anything")
        assertEquals(1, api.parseCalls, "second read served from parsed-model cache")
    }

    private class RecordingApi : WikiApi {
        val asked = mutableListOf<String>()
        override suspend fun search(language: WikiLanguage, query: String): SearchResponse {
            asked += "${language.code}:search:$query"
            return SearchResponse(SearchQuery(listOf(SearchHit("${language.code} $query"))))
        }
        override suspend fun pageProps(language: WikiLanguage, title: String): PagepropsResponse {
            asked += "${language.code}:props:$title"
            return PagepropsResponse(PagesQuery(listOf(PageInfo(title, null))))
        }
        override suspend fun parseArticle(language: WikiLanguage, title: String): ParseResponse {
            asked += "${language.code}:parse:$title"
            return ParseResponse(ParsePayload(title, "<p>${language.code}</p>"))
        }
    }

    @Test
    fun `the same words on two wikis are two searches and two cache entries`() = runBlocking {
        val api = RecordingApi()
        val repo = WikiRepository(api)
        val de = WikiLanguage.byCode("de")!!
        assertEquals("en Mercury", repo.search(EN, "Mercury").single().title)
        assertEquals("de Mercury", repo.search(de, "Mercury").single().title)
        repo.search(de, "Mercury")
        assertEquals(listOf("en:search:Mercury", "de:search:Mercury"), api.asked, "each wiki asked once, then cached")
    }

    @Test
    fun `an article is fetched from its own wiki and cached per wiki`() = runBlocking {
        val api = RecordingApi()
        val repo = WikiRepository(api)
        val fr = WikiLanguage.byCode("fr")!!
        val en = repo.article(EN, "Paris")
        val french = repo.article(fr, "Paris")
        repo.article(fr, "Paris")
        repo.isDisambiguation(fr, "Paris")
        assertEquals(listOf("en:parse:Paris", "fr:parse:Paris", "fr:props:Paris"), api.asked)
        assertTrue(en != french, "two wikis' Paris are two documents")
    }

    @Test
    fun `notes the extractor writes into an article are in that wiki's language`() = runBlocking {
        val api = FakeApi()
        api.parseText = "<div class=\"mw-parser-output\"><p>Vorher.</p>" +
            "<math display=\"block\"><mlongdiv><mn>3</mn><mn>12</mn></mlongdiv></math></div>"
        val de = WikiLanguage.byCode("de")!!
        val doc = WikiRepository(api).article(de, "Division")
        assertTrue(
            Block.Notice(Strings.of(de).equationNotShown) in doc.blocks,
            "German page, German note: ${doc.blocks}",
        )
    }

    // --- MediaWiki 200-with-error envelopes (M4-review finding 1) ---

    private class ErrorEnvelopeApi : WikiApi {
        var calls = 0
        override suspend fun search(language: WikiLanguage, query: String): SearchResponse {
            calls++
            return SearchResponse(query = null) // {"error":...} decodes to null query
        }
        override suspend fun pageProps(language: WikiLanguage, title: String): PagepropsResponse {
            calls++
            return PagepropsResponse(query = null)
        }
        override suspend fun parseArticle(language: WikiLanguage, title: String): ParseResponse {
            calls++
            return ParseResponse(parse = null)
        }
    }

    @Test
    fun `api error envelope on search throws and caches nothing`() = runBlocking {
        val api = ErrorEnvelopeApi()
        val repo = WikiRepository(api)
        assertFailsWith<java.io.IOException> { repo.search(EN, "mercury") }
        assertFailsWith<java.io.IOException> { repo.search(EN, "mercury") }
        assertEquals(2, api.calls, "an error result must never be cached")
    }

    @Test
    fun `api error envelope on article throws instead of yielding a blank document`() = runBlocking {
        val api = ErrorEnvelopeApi()
        val repo = WikiRepository(api)
        assertFailsWith<java.io.IOException> { repo.article(EN, "Gone") }
        assertFailsWith<java.io.IOException> { repo.disambigSections(EN, "Gone") }
        assertFailsWith<java.io.IOException> { repo.isDisambiguation(EN, "Gone") }
        Unit
    }

    @Test
    fun `disambig sections parse from the raw tree and cache separately`() = runBlocking {
        val api = FakeApi()
        api.parseText = """
            <div class="mw-parser-output">
            <ul><li><a href="/wiki/Mercury_(planet)" title="Mercury (planet)">Mercury (planet)</a>, a planet</li></ul>
            </div>
        """.trimIndent()
        val repo = WikiRepository(api)
        val sections = repo.disambigSections(EN, "Mercury")
        assertEquals("Mercury (planet)", sections.single().entries.single().title)
        repo.disambigSections(EN, "Mercury")
        assertEquals(1, api.parseCalls, "sections cached")
    }
}
