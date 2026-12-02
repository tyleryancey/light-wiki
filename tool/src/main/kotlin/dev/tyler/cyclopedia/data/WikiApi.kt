package dev.tyler.cyclopedia.data

import dev.tyler.cyclopedia.lang.WikiLanguage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URLEncoder

// --- DTOs: MediaWiki API, formatversion=2 ---

@Serializable
data class SearchResponse(val query: SearchQuery? = null)

@Serializable
data class SearchQuery(val search: List<SearchHit> = emptyList())

@Serializable
data class SearchHit(val title: String, val snippet: String = "")

@Serializable
data class PagepropsResponse(val query: PagesQuery? = null)

@Serializable
data class PagesQuery(val pages: List<PageInfo> = emptyList())

@Serializable
data class PageInfo(
    val title: String = "",
    val pageprops: Map<String, String>? = null,
) {
    /** formatversion=2: the `disambiguation` key is present (empty string) on disambig pages. */
    val isDisambiguation: Boolean get() = pageprops?.containsKey("disambiguation") == true
}

@Serializable
data class ParseResponse(val parse: ParsePayload? = null)

@Serializable
data class ParsePayload(val title: String = "", val text: String = "")

// --- Host allowlist ---

/**
 * The only hosts this tool ever contacts — an enumerated set, never a
 * pattern. Asserted at the client seam on every request, which makes the
 * vetting-defense claim mechanical:
 *
 * - The fourteen language editions in [WikiLanguage.ALL] (`en.wikipedia.org`,
 *   `de.wikipedia.org`, …) — the API (search, pageprops, parse) of whichever
 *   one the reader picked. Listed host by host: a `*.wikipedia.org` pattern
 *   would also admit wikis the tool does not ship (`ru`, `test`, `www`).
 * - `upload.wikimedia.org` — original media files: audio clips, and the
 *   images that are not thumbnails.
 * - `thumb.wikimedia.org` — article image thumbnails. Wikipedia moved its
 *   thumbnails here in autumn 2026; the same files still answer on
 *   `upload.wikimedia.org`, but the page HTML now names this host.
 * - `maps.wikimedia.org` — static Kartographer map images (an OpenStreetMap
 *   rendering; the renderer credits it under every map).
 */
object WikiHosts {
    val ALLOWED: Set<String> = WikiLanguage.ALL.map { it.host }.toSet() + setOf(
        "upload.wikimedia.org",
        "thumb.wikimedia.org",
        "maps.wikimedia.org",
    )

    fun assertAllowed(url: String) {
        val uri = java.net.URI(url)
        require(uri.scheme == "https") { "non-https request refused: $url" }
        require(uri.port == -1) { "explicit port refused: $url" }
        require(uri.host in ALLOWED) { "host not on the allowlist: $url" }
    }

    /** One UA for every request the tool makes — API and images alike. */
    const val USER_AGENT = "Cyclopedia/0.1 (+https://github.com/tyleryancey/light-cyclopedia)"
}

/**
 * The one OkHttp client behind every request the tool makes — Ktor rides it
 * via `preconfigured`, and image fetches use it directly. One client means
 * one connection pool and one dispatcher thread pool instead of two, and its
 * interceptors enforce the request policy (allowlist + User-Agent) at the
 * seam so no call site can forget either. The policy runs both as an
 * application interceptor (fails fast, before any connection) and as a
 * network interceptor (covers every redirect hop OkHttp follows — a
 * redirect off the allowlist is refused, not silently followed). The
 * explicit assertAllowed calls at the API and image call sites remain as
 * defense-in-depth.
 */
object WikiHttp {

    private val policy = okhttp3.Interceptor { chain ->
        val request = chain.request()
        try {
            WikiHosts.assertAllowed(request.url.toString())
        } catch (e: IllegalArgumentException) {
            // Must be IOException inside an interceptor: OkHttp's async path
            // rethrows anything else on its dispatcher thread (process death
            // on Android). IOException routes to the callers' existing calm
            // error handling — Error+RETRY for API calls, drop-figure for
            // images.
            throw IOException(e.message, e)
        }
        chain.proceed(
            request.newBuilder().header("User-Agent", WikiHosts.USER_AGENT).build(),
        )
    }

    val client: okhttp3.OkHttpClient = okhttp3.OkHttpClient.Builder()
        .addInterceptor(policy)
        .addNetworkInterceptor(policy)
        .build()
}

// --- API surface ---

/** Every call names the wiki it asks: [WikiLanguage.host]. */
interface WikiApi {
    suspend fun search(language: WikiLanguage, query: String): SearchResponse
    suspend fun pageProps(language: WikiLanguage, title: String): PagepropsResponse
    suspend fun parseArticle(language: WikiLanguage, title: String): ParseResponse
}

/**
 * Live MediaWiki client — Ktor with the OkHttp engine (the `examples/weather`
 * stack). GET only, `formatversion=2`, descriptive User-Agent per Wikimedia
 * etiquette, and the host allowlist asserted on every request.
 */
class KtorWikiApi : WikiApi {

    private val client = HttpClient(OkHttp) {
        engine { preconfigured = WikiHttp.client }
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

    private suspend inline fun <reified T> get(url: String): T {
        WikiHosts.assertAllowed(url)
        val response = client.get(url)
        if (!response.status.isSuccess()) {
            throw IOException("Wikipedia HTTP ${response.status.value}")
        }
        return response.body()
    }

    override suspend fun search(language: WikiLanguage, query: String): SearchResponse =
        get("${base(language)}?action=query&list=search&srsearch=${enc(query)}&srlimit=20&format=json&formatversion=2")

    override suspend fun pageProps(language: WikiLanguage, title: String): PagepropsResponse =
        get("${base(language)}?action=query&prop=pageprops&ppprop=disambiguation&redirects=1&titles=${enc(title)}&format=json&formatversion=2")

    override suspend fun parseArticle(language: WikiLanguage, title: String): ParseResponse =
        get("${base(language)}?action=parse&prop=text&redirects=1&page=${enc(title)}&format=json&formatversion=2")

    private fun enc(s: String): String = URLEncoder.encode(s.trim(), Charsets.UTF_8.name())

    private fun base(language: WikiLanguage): String = "https://${language.host}/w/api.php"
}
