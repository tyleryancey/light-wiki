package dev.tyler.cyclopedia.lang

/**
 * One shipped Wikipedia language edition.
 *
 * The slate is not a product cut — it is *the set of languages the LP3 can
 * type*. The phone's keyboard registry holds exactly two layouts, both
 * `Locale.ENGLISH`, behind a sealed `Layout` interface, and the SDK text
 * editor never opens an `InputConnection`, so no system IME is reachable
 * either. What rescues Western Europe is the long-press accent layer
 * (`EnShared.extendedCharMapping`): 22 base keys yielding 98 Latin-Extended
 * characters, which covers every alphabet below with no gaps. Languages the
 * accent layer cannot fully spell (tr, cs, hu, ro, vi) and every non-Latin
 * script are deliberately absent.
 *
 * [badge] is the top-bar button label, held as a field rather than derived,
 * because `simple` uppercases to something too wide for the bar.
 *
 * Evidence for all of the above: the round-3 design spec in
 * tyleryancey/light-cyclopedia-dev (docs/superpowers/specs/
 * 2026-07-30-languages-and-search-shortcut-design.md §1), which records the
 * keyboard decompilation. Re-checked 2026-11-29 against light-keyboard
 * v0.0.21, the version SDK 0.2.12 pins: the accent layer is unchanged.
 */
data class WikiLanguage(
    val code: String,
    val host: String,
    val autonym: String,
    val badge: String,
) {
    companion object {
        // TRAP for the next language added to ALL: host = "$code.wikipedia.org"
        // is correct for every code in today's slate, but it is NOT a general
        // rule. Seven live wikis key their sitematrix `site[].url` on a
        // DIFFERENT code than their ISO language code: gsw->als, lzh->zh-classical,
        // nan->zh-min-nan, rup->roa-rup, sgs->bat-smg, vro->fiu-vro, yue->zh-yue.
        // Deepening the slate must key host off the sitematrix site[].url, never
        // derive it from `code` — this shortcut will silently produce a
        // nonexistent host for any of those seven. WikiHostsTest pins ALLOWED to
        // literal hosts as partial mitigation, but its failure message
        // prints the actual (wrong) set, so the tempting "fix" is to paste that
        // wrong host back in rather than looking up the real one.
        private fun of(code: String, autonym: String, badge: String = code.uppercase()) =
            WikiLanguage(code = code, host = "$code.wikipedia.org", autonym = autonym, badge = badge)

        /**
         * Chooser order: English first (the default), Simple English beside
         * it, then the remaining twelve by article count as measured
         * 2026-07-30 — de 3.14M down to da 0.32M.
         */
        val ALL: List<WikiLanguage> = listOf(
            of("en", "English"),
            of("simple", "Simple English", badge = "SMP"),
            of("de", "Deutsch"),
            of("fr", "Français"),
            of("sv", "Svenska"),
            of("nl", "Nederlands"),
            of("es", "Español"),
            of("it", "Italiano"),
            of("pl", "Polski"),
            of("pt", "Português"),
            of("ca", "Català"),
            of("id", "Bahasa Indonesia"),
            of("fi", "Suomi"),
            of("da", "Dansk"),
        )

        val EN: WikiLanguage = ALL.first { it.code == "en" }

        private val BY_CODE: Map<String, WikiLanguage> = ALL.associateBy { it.code }

        /** Null for anything not shipped — callers fall back to [EN]. */
        fun byCode(code: String?): WikiLanguage? = code?.let { BY_CODE[it] }
    }
}
