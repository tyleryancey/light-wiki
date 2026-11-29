package dev.tyler.cyclopedia.lang

/**
 * Where a wiki marks up its pointer notes, navigation boxes and chrome
 * differently from English. Measured 2026-11-29 on the same five or six
 * articles in every shipped language (Mercury (planet), Albert Einstein,
 * Paris, Python, Mars, and the Mercury disambiguation page), by class
 * census of the `action=parse` output.
 *
 * Class names never mean something different on another wiki, so the
 * navigation-box and chrome sets apply everywhere; pointer-note classes are
 * kept per wiki because a few of them ("detail", "disambig") are generic
 * words that could turn up elsewhere.
 */
object Markup {

    /** Pointer notes every wiki marks the English way. `rellink` is the older English name, still used on es. */
    val HATNOTE_CLASSES: Set<String> = setOf("hatnote", "dablink", "rellink")

    /**
     * Each wiki's own pointer-note classes, beyond [HATNOTE_CLASSES]:
     * de "→ Hauptartikel:", "Siehe auch:", "X ist eine Weiterleitung auf
     * diesen Artikel"; fi "Tämä artikkeli käsittelee …"; pl "Ten artykuł
     * dotyczy …", "Osobny artykuł:"; da "Hovedartikel:". Two notes are
     * recognized by shape rather than class, in the pipeline: de's
     * "Der Titel dieses Artikels ist mehrdeutig" box, and fr's
     * "Article détaillé" banner.
     */
    fun hatnoteClasses(language: WikiLanguage): Set<String> = LOCAL_HATNOTES[language.code] ?: emptySet()

    private val LOCAL_HATNOTES: Map<String, Set<String>> = mapOf(
        "de" to setOf("hauptartikel", "sieheauch", "vorlage-weiterleitungshinweis"),
        "fi" to setOf("article-about-box"),
        "pl" to setOf("disambig", "mainarticle", "relarticle"),
        "da" to setOf("detail"),
    )

    /**
     * Navigation boxes under their local names — de `navileiste`, nl
     * `navigatie`, fi (and older pages anywhere) `NavFrame`, fr
     * `navbox-container`. Dropped with a note, like an English `navbox`.
     */
    val NAVBOX_CLASSES: Set<String> = setOf("navbox", "navileiste", "navigatie", "NavFrame", "navbox-container")

    /**
     * Chrome dropped without a note, checked before the pointer-note rule
     * because some of it carries a pointer-note class: fr's "Vous lisez un
     * article de qualité" label, es's authority-control box. de's authority
     * control (`normdaten-typ-p`, `-g`, `-s`, …) is matched by prefix.
     */
    val CHROME_CLASSES: Set<String> = setOf("bandeau-entete-label", "mw-authority-control")

    const val CHROME_CLASS_PREFIX = "normdaten"
}
