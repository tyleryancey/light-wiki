package dev.tyler.cyclopedia.lang

/**
 * Every word the tool itself writes, per reading language: the screens,
 * the error copy, the accessibility labels, and the notes it places inside
 * articles. Pure JVM, so the whole table sits in the unit gate.
 *
 * Machine translations with no native-speaker review — kept short and
 * literal so a stiff rendering still reads as intended. Where Wikipedia's
 * own interface has the same phrase (Search, Contents, "(Top)", the map
 * credit, the search placeholder), the wiki's wording is used, read from
 * `allmessages` on 2026-11-29. Screen copy carried over from the dev
 * repo's round-3 table, which a live `allmessages` spot-check corrected.
 * Flag the table for a native-speaker pass before any public ship.
 *
 * Templates hold `{1}`, `{2}` and `{n}` placeholders, filled by [fill].
 */
data class Strings(
    // Search
    val search: String,
    val searchPlaceholder: String,
    val idleHint: String,
    val searching: String,
    val noResults: String,
    val clearSearch: String,
    // Shared
    val loading: String,
    val retry: String,
    val back: String,
    val language: String,
    // Article
    val contents: String,
    val top: String,
    val closeContents: String,
    val smallerText: String,
    val largerText: String,
    // Errors
    val errorOffline: String,
    val errorTimeout: String,
    val errorNetwork: String,
    val errorUnknown: String,
    // Pictures and recordings
    val image: String,
    val map: String,
    val videoStill: String,
    val closeImage: String,
    val pictureFailed: String,
    /** `{1}` this picture, `{2}` how many. */
    val pageOf: String,
    /** `{1}` the recording's title. */
    val play: String,
    val pause: String,
    val recordingFailed: String,
    /** A recording's title when the page gives none. */
    val recording: String,
    // Notes inside articles
    val equationNotShown: String,
    val inlineEquationNotShown: String,
    /** A formula's spoken label when it has nothing else to read. */
    val equation: String,
    val videoNotShown: String,
    val mapCredit: String,
    /** `{1}` the places pinned on a location map, comma-separated. */
    val marked: String,
    val omissions: OmissionWords,
    /** Joins the last two names of a list ("A, B and C"). */
    val listAnd: String,
    val openQuote: String,
    val closeQuote: String,
    /** Whether section names in a note are quoted (English leaves them bare). */
    val quoteSections: Boolean,
    val plural: Plural,
    /** The caption prefix Kartographer puts on a map, replaced by [map] because here the map is a still picture. */
    val interactiveMap: String? = null,
) {
    fun fill(template: String, vararg values: String): String {
        var out = template
        values.forEachIndexed { i, v -> out = out.replace("{${i + 1}}", v) }
        return out
    }

    fun count(counted: Counted, n: Int): String = when {
        n == 1 -> counted.one
        plural.category(n) == Plural.Category.FEW -> counted.few.replace("{n}", n.toString())
        else -> counted.other.replace("{n}", n.toString())
    }

    fun quoted(name: String): String = openQuote + name + closeQuote

    /** "A", "A and B", "A, B and C". */
    fun joinList(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + listAnd + names.last()
    }

    /** Field name → value, for the completeness test. */
    fun all(): List<Pair<String, String>> = listOf(
        "search" to search, "searchPlaceholder" to searchPlaceholder, "idleHint" to idleHint,
        "searching" to searching, "noResults" to noResults, "clearSearch" to clearSearch,
        "loading" to loading, "retry" to retry, "back" to back, "language" to language,
        "contents" to contents, "top" to top, "closeContents" to closeContents,
        "smallerText" to smallerText, "largerText" to largerText,
        "errorOffline" to errorOffline, "errorTimeout" to errorTimeout,
        "errorNetwork" to errorNetwork, "errorUnknown" to errorUnknown,
        "image" to image, "map" to map, "videoStill" to videoStill, "closeImage" to closeImage,
        "pictureFailed" to pictureFailed, "pageOf" to pageOf, "play" to play, "pause" to pause,
        "recordingFailed" to recordingFailed, "recording" to recording,
        "equationNotShown" to equationNotShown, "inlineEquationNotShown" to inlineEquationNotShown, "equation" to equation,
        "videoNotShown" to videoNotShown, "mapCredit" to mapCredit, "marked" to marked,
    ) + omissions.all()

    companion object {
        fun of(language: WikiLanguage): Strings = TABLE[language.code] ?: EN

        /** Exposed so tests can see a missing row the English fallback would hide. */
        internal val codes: Set<String> get() = TABLE.keys

        private val TABLE: Map<String, Strings> by lazy {
            mapOf(
                "en" to EN, "simple" to StringsTable.SIMPLE, "de" to StringsTable.DE,
                "fr" to StringsTable.FR, "sv" to StringsTable.SV, "nl" to StringsTable.NL,
                "es" to StringsTable.ES, "it" to StringsTable.IT, "pl" to StringsTable.PL,
                "pt" to StringsTable.PT, "ca" to StringsTable.CA, "id" to StringsTable.ID,
                "fi" to StringsTable.FI, "da" to StringsTable.DA,
            )
        }

        /** The v1 English copy, unchanged: every string that was inline in ui/ and model/ before this table. */
        val EN: Strings by lazy { StringsTable.EN }
    }
}

/** One thing, counted: [one] for a single one, [other] (and Polish [few]) with `{n}`. */
data class Counted(val one: String, val other: String, val few: String = other)

/** The sentences of a "not shown" note, one per kind of thing left out. */
data class OmissionWords(
    /** `{1}` one section name. */
    val sectionNamed: String,
    /** `{1}` a list of section names. */
    val sectionsNamed: String,
    val sections: Counted,
    val sidebarNamed: String,
    val sidebarsNamed: String,
    val sidebars: Counted,
    val navboxes: Counted,
    val linkBoxes: Counted,
    val charts: Counted,
    val timelines: Counted,
    val audioClips: Counted,
    val videos: Counted,
    val other: String,
) {
    fun all(): List<Pair<String, String>> = listOf(
        "sectionNamed" to sectionNamed, "sectionsNamed" to sectionsNamed,
        "sidebarNamed" to sidebarNamed, "sidebarsNamed" to sidebarsNamed, "other" to other,
    ) + listOf(
        "sections" to sections, "sidebars" to sidebars, "navboxes" to navboxes, "linkBoxes" to linkBoxes,
        "charts" to charts, "timelines" to timelines, "audioClips" to audioClips, "videos" to videos,
    ).flatMap { (name, c) -> listOf("$name.one" to c.one, "$name.other" to c.other, "$name.few" to c.few) }
}

/** How a language picks the plural form for a count of two or more. */
enum class Plural {
    /** One form for every count above one (and Indonesian, which has none). */
    SIMPLE,

    /** Polish: 2–4, 22–24, … take the "few" form, the rest the "many" form. */
    POLISH;

    enum class Category { FEW, OTHER }

    fun category(n: Int): Category = when (this) {
        SIMPLE -> Category.OTHER
        POLISH -> if (n % 10 in 2..4 && n % 100 !in 12..14) Category.FEW else Category.OTHER
    }
}
