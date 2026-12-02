package dev.tyler.cyclopedia.lang

/**
 * Trailing section headings dropped per `rendering-exclusions.md` §1 — the
 * "the screen ends where the article ends" rule, in each wiki's own words.
 *
 * Derived, not guessed: `tool/scripts/harvest-appendix-ids.py` maps a fixed
 * English seed set across languages via `prop=langlinks` and counts trailing
 * level-2 anchors. The non-English rows are its 2026-07-30 run (entries on ≥3
 * of 8 sampled articles) plus well-known variants hand-added alongside; the
 * English row is the hand-measured v1.1 set.
 *
 * Incomplete by construction — German alone yielded twelve distinct trailing
 * headings across eight articles. An unmatched heading degrades quietly (its
 * section renders) rather than loudly, which is why a partial table is
 * acceptable and a wrong one would not be. Re-run the script after any
 * MediaWiki drift.
 *
 * `nl` and `da` came back thinner than their neighbours in the first harvest
 * (top hits at 4/8 and 6/8 where others sit at 8/8); their rows carry
 * hand-added variants and deserve a deeper harvest before being trusted.
 */
object AppendixIds {

    fun forLanguage(language: WikiLanguage): Set<String> =
        TABLE[language.code] ?: TABLE.getValue("en")

    /** Exposed only so tests can catch a missing/mis-keyed row that `forLanguage`'s fallback hides. */
    internal val codes: Set<String> get() = TABLE.keys

    private val TABLE: Map<String, Set<String>> = mapOf(
        // English is the v1.1 set, moved here unchanged from ArticlePipeline.
        "en" to setOf(
            "See_also",
            "References",
            "External_links",
            "Further_reading",
            // Measured against this repo's own fixture corpus 2026-07-30, contents
            // read rather than inferred: Citations (great-wave 92 li / 43 cite;
            // fourier short-form refs), General_and_cited_sources (27/27),
            // Works_cited (list-presidents 72/72).
            // NOT here, deliberately: Notes and Explanatory_notes hold
            // author-written prose; Sources is a genuine content heading on
            // river and history articles (Nile#Sources is the headwaters
            // section); and Bibliography, in v1's drop set, is the works-list
            // section on biographies (George Orwell's is the subject's own
            // books) — removed in v1.1. The heading id is the only signal and
            // the text is the only way to tell apparatus from content, so an
            // ambiguous id stays out: rendering apparatus is recoverable noise,
            // deleting content is not.
            "Citations",
            "General_and_cited_sources",
            "Works_cited",
            // Composite headings (Tyler, 2026-11-28): sections that pool
            // explanatory notes with the citation list. Mostly apparatus; the
            // ruling accepts losing the occasional explanatory note in them.
            // Measured on enwiki 2026-11-28 by heading search: Notes and
            // references ~21k pages, References and notes ~3.9k, the other four
            // a few hundred each. Plain Notes/Footnotes stay kept (prose).
            "Notes_and_references",
            "References_and_notes",
            "Notes_and_citations",
            "Citations_and_notes",
            "Notes_and_sources",
            "Sources_and_notes",
        ),
        // `Sources` stays out, as on en: simple reuses English headings, and
        // there it can head content (a river's headwaters).
        "simple" to setOf(
            "Related_pages", "References", "Other_websites",
            "Further_reading",
        ),
        "de" to setOf(
            "Einzelnachweise", "Weblinks", "Literatur", "Siehe_auch",
            "Quellen", "Nachweise",
        ),
        "fr" to setOf(
            "Notes_et_références", "Voir_aussi", "Liens_externes",
            "Bibliographie", "Références", "Annexes", "Articles_connexes",
        ),
        "es" to setOf(
            "Véase_también", "Referencias", "Enlaces_externos",
            "Bibliografía",
        ),
        "it" to setOf(
            "Note", "Voci_correlate", "Altri_progetti",
            "Collegamenti_esterni", "Bibliografia",
        ),
        "nl" to setOf(
            "Externe_links", "Zie_ook", "Bronnen", "Referenties",
            "Literatuur", "Bronvermelding",
        ),
        "pl" to setOf(
            "Zobacz_też", "Przypisy", "Linki_zewnętrzne", "Bibliografia",
        ),
        "pt" to setOf(
            "Referências", "Ligações_externas", "Ver_também",
            "Bibliografia",
        ),
        "sv" to setOf(
            "Se_även", "Referenser", "Externa_länkar", "Vidare_läsning",
            "Källor",
        ),
        "ca" to setOf(
            "Referències", "Enllaços_externs", "Vegeu_també",
            "Bibliografia",
        ),
        "id" to setOf(
            "Lihat_pula", "Referensi", "Pranala_luar", "Bacaan_lanjutan",
            "Daftar_pustaka",
        ),
        "fi" to setOf(
            "Lähteet", "Aiheesta_muualla", "Katso_myös", "Kirjallisuutta",
            "Viitteet",
        ),
        "da" to setOf(
            "Se_også", "Eksterne_henvisninger", "Referencer",
            "Litteratur", "Kilder",
        ),
    )
}
