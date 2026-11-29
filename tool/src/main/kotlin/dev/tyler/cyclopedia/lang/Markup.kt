package dev.tyler.cyclopedia.lang

/**
 * Where a wiki marks up its pointer notes, navigation boxes and chrome
 * differently from English. Measured 2026-11-29 on the same five or six
 * articles in every shipped language (Mercury (planet), Albert Einstein,
 * Paris, Python, Mars, and the Mercury disambiguation page), by class
 * census of the `action=parse` output.
 *
 * The navigation-box and chrome names are specific enough to apply on every
 * wiki; pointer-note classes, and the generic `NavFrame`, are kept per wiki
 * because a few of them ("detail", "disambig") are generic words that could
 * turn up elsewhere.
 */
object Markup {

    /**
     * Each wiki's own pointer-note classes, beyond the `hatnote`, `dablink`
     * and older `rellink` (still on es) that every wiki uses:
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
     * `navigatie`, fr `navbox-container`. Dropped with a note, like an
     * English `navbox`. The disambiguation chooser skips these and every
     * wiki's own ([LOCAL_NAVBOXES]) as chrome.
     */
    val NAVBOX_CLASSES: Set<String> = setOf("navbox", "navileiste", "navigatie", "navbox-container")

    /** The navigation-box classes of [language]'s articles: [NAVBOX_CLASSES] and its own. */
    fun navboxClasses(language: WikiLanguage): Set<String> =
        LOCAL_NAVBOXES[language.code]?.let { NAVBOX_CLASSES + it } ?: NAVBOX_CLASSES

    /**
     * fi's navigation boxes are `NavFrame`s. Elsewhere `NavFrame` is the old
     * generic collapsible frame, which can wrap content rather than
     * navigation, so it is a navigation box on fi only.
     */
    val LOCAL_NAVBOXES: Map<String, Set<String>> = mapOf("fi" to setOf("NavFrame"))

    /**
     * Chrome dropped without a note, checked before the pointer-note rule
     * because some of it carries a pointer-note class: fr's "Vous lisez un
     * article de qualité" label, es's authority-control box. de's authority
     * control (`normdaten-typ-p`, `-g`, `-s`, …) is matched by prefix.
     */
    val CHROME_CLASSES: Set<String> = setOf("bandeau-entete-label", "mw-authority-control")

    const val CHROME_CLASS_PREFIX = "normdaten"
}
