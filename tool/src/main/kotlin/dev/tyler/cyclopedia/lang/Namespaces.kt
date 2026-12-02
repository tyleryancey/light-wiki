package dev.tyler.cyclopedia.lang

/**
 * Non-article namespace names, per wiki, for the disambiguation chooser and
 * the hatnote links (`rendering-exclusions.md` §8). A link into any of these
 * is chrome, not an article. Any name ending in `_talk` is excluded as well,
 * by rule rather than by table ([dev.tyler.cyclopedia.pipeline.WikiLinks]).
 *
 * A static table rather than a runtime `siteinfo` fetch: it keeps the network
 * contract at exactly three endpoints — a claim the vetting defense makes
 * mechanically checkable — and costs no round trip.
 *
 * **Generated, not hand-written**, by `tool/scripts/harvest-namespaces.py`.
 * A hand-authored draft of this table was measured against live `siteinfo`
 * and found to be missing 17–31 names per language, including ones a
 * disambiguation page really links (`Portail`, `Portale`, `Anexo`,
 * `Wikiproyecto`). Re-run the script rather than editing rows by hand; a
 * table that looks plausible while being incomplete reads as covered when
 * it is not.
 *
 * Every row also keeps the canonical English names, which MediaWiki accepts
 * as aliases on every wiki.
 */
object Namespaces {

    fun nonArticle(language: WikiLanguage): Set<String> =
        BY_CODE[language.code] ?: CANONICAL

    /** Built once per wiki: the hatnote and chooser checks ask per link. */
    private val BY_CODE: Map<String, Set<String>> by lazy {
        WikiLanguage.ALL.associate { it.code to CANONICAL + (LOCALIZED[it.code] ?: emptySet()) }
    }

    /** Accepted on every wiki, whatever the local name. */
    private val CANONICAL = setOf(
        "File", "Image", "Media", "Wikipedia", "WP", "Help",
        "Category", "Template", "Special", "Portal", "Talk", "User",
        "User_talk", "Wikipedia_talk", "Template_talk", "Category_talk",
        "MediaWiki", "MediaWiki_talk", "Module",
        "Draft", "TimedText", "Event", "Gadget", "Gadget_definition",
    )

    // Generator output (tool/scripts/harvest-namespaces.py, run 2026-07-30
    // against live siteinfo), pasted verbatim. `en` and `simple` came back
    // nearly empty of anything CANONICAL doesn't already cover — dropped by
    // the script itself, per its own printed comment.
    private val LOCALIZED: Map<String, Set<String>> = mapOf(
        "de" to setOf("BD", "Benutzer", "Benutzer_Diskussion", "Benutzerin", "Benutzerin_Diskussion", "Bild", "Bild_Diskussion", "Datei", "Datei_Diskussion", "Diskussion", "H", "HD", "Hilfe", "Hilfe_Diskussion", "Image", "Image_talk", "Kategorie", "Kategorie_Diskussion", "MediaWiki", "MediaWiki_Diskussion", "Medium", "Modul", "Modul_Diskussion", "P", "PD", "Portal", "Portal_Diskussion", "Spezial", "TimedText", "TimedText_talk", "Veranstaltung", "Veranstaltung_Diskussion", "Vorlage", "Vorlage_Diskussion", "WD", "WP", "Wikipedia", "Wikipedia_Diskussion", "Wikipedia_talk"),
        "fr" to setOf("Aide", "Catégorie", "DW", "Discussion", "Discussion_Aide", "Discussion_Catégorie", "Discussion_Fichier", "Discussion_Image", "Discussion_MediaWiki", "Discussion_Modèle", "Discussion_Portail", "Discussion_Projet", "Discussion_Référence", "Discussion_Utilisateur", "Discussion_Utilisatrice", "Discussion_Wikipedia", "Discussion_Wikipédia", "Discussion_aide", "Discussion_catégorie", "Discussion_fichier", "Discussion_module", "Discussion_modèle", "Discussion_utilisateur", "Discussion_utilisatrice", "Discuter", "Event", "Event_talk", "Fichier", "Image", "Image_talk", "MediaWiki", "Module", "Modèle", "Média", "Portail", "Projet", "Référence", "Spécial", "Sujet", "TimedText", "TimedText_talk", "Utilisateur", "Utilisatrice", "WP", "Wikipedia", "Wikipedia_talk", "Wikipédia"),
        "sv" to setOf("Användardiskussion", "Användare", "Bild", "Bilddiskussion", "Diskussion", "Education_Program", "Education_Program_talk", "Event", "Event_talk", "Fil", "Fildiskussion", "Hjälp", "Hjälp_diskussion", "Hjälpdiskussion", "Image", "Image_talk", "Kategori", "Kategoridiskussion", "Mall", "Malldiskussion", "Media", "MediaWiki", "MediaWiki-diskussion", "MediaWiki_diskussion", "Modul", "Moduldiskussion", "Portal", "Portaldiskussion", "Special", "TimedText", "TimedText_talk", "WP", "Wikipedia", "Wikipedia_talk", "Wikipediadiskussion", "Ämne"),
        "nl" to setOf("Afbeelding", "Bestand", "Categorie", "Event", "Event_talk", "Gebruiker", "H", "Help", "Image", "Image_talk", "Media", "MediaWiki", "Module", "Overleg", "Overleg_MediaWiki", "Overleg_Wikipedia", "Overleg_afbeelding", "Overleg_bestand", "Overleg_categorie", "Overleg_gebruiker", "Overleg_help", "Overleg_module", "Overleg_portaal", "Overleg_sjabloon", "P", "Portaal", "Sjabloon", "Speciaal", "TimedText", "TimedText_talk", "WP", "Wikipedia", "Wikipedia_talk"),
        "es" to setOf("Anexo", "Anexo_discusión", "Archivo", "Archivo_discusión", "Ayuda", "Ayuda_discusión", "CAT", "Categoría", "Categoría_discusión", "Discusión", "Especial", "Evento", "Evento_discusión", "Image", "Image_talk", "Imagen", "Imagen_discusión", "MediaWiki", "MediaWiki_discusión", "Medio", "Módulo", "Módulo_discusión", "PR", "Plantilla", "Plantilla_discusión", "Portal", "Portal_discusión", "TimedText", "TimedText_talk", "Usuaria", "Usuaria_discusión", "Usuario", "Usuario_discusión", "WP", "Wikipedia", "Wikipedia_discusión", "Wikipedia_talk", "Wikiproyecto", "Wikiproyecto_discusión"),
        "it" to setOf("Aiuto", "Bozza", "CAT", "Categoria", "DP", "DW", "Discussione", "Discussioni_MediaWiki", "Discussioni_Wikipedia", "Discussioni_aiuto", "Discussioni_bozza", "Discussioni_categoria", "Discussioni_evento", "Discussioni_file", "Discussioni_immagine", "Discussioni_modulo", "Discussioni_portale", "Discussioni_progetto", "Discussioni_template", "Discussioni_utente", "Evento", "File", "Image", "Image_talk", "Immagine", "Media", "MediaWiki", "Modulo", "Portale", "Progetto", "Speciale", "T", "Template", "TimedText", "TimedText_talk", "Utente", "WP", "Wikipedia", "Wikipedia_talk"),
        "pl" to setOf("Dyskusja", "Dyskusja_MediaWiki", "Dyskusja_Wikipedii", "Dyskusja_grafiki", "Dyskusja_kategorii", "Dyskusja_modułu", "Dyskusja_pliku", "Dyskusja_pomocy", "Dyskusja_portalu", "Dyskusja_szablonu", "Dyskusja_wikipedystki", "Dyskusja_wikipedysty", "Dyskusja_wikiprojektu", "Dyskusja_wydarzenia", "Grafika", "Image", "Image_talk", "Kategoria", "Media", "MediaWiki", "Moduł", "Plik", "Pomoc", "Portal", "Specjalna", "Szablon", "TimedText", "TimedText_talk", "WP", "Wikipedia", "Wikipedia_talk", "Wikipedysta", "Wikipedystka", "Wikiprojekt", "Wydarzenie", "Wątek"),
        "pt" to setOf("Ajuda", "Ajuda_Discussão", "Arquivo", "Arquivo_Discussão", "CAT", "Categoria", "Categoria_Discussão", "Discussão", "Discussão_Portal", "Education_Program", "Education_Program_talk", "Especial", "Evento", "Evento_Discussão", "Ficheiro", "Ficheiro_Discussão", "Image", "Image_talk", "Imagem", "Imagem_Discussão", "Livro", "Livro_Discussão", "MediaWiki", "MediaWiki_Discussão", "Multimédia", "Módulo", "Módulo_Discussão", "PRE", "Portal", "Portal_Discussão", "Predefinição", "Predefinição_Discussão", "TimedText", "TimedText_talk", "Tópico", "Usuária", "Usuária_Discussão", "Usuário", "Usuário(a)", "Usuário(a)_Discussão", "Usuário_Discussão", "Utilizador", "Utilizador(a)", "Utilizador(a)_Discussão", "Utilizador_Discussão", "Utilizadora", "Utilizadora_Discussão", "WP", "Wikipedia", "Wikipedia_Discussão", "Wikipedia_talk", "Wikipédia", "Wikipédia_Discussão"),
        "ca" to setOf("Ajuda", "Ajuda_Discussió", "Categoria", "Categoria_Discussió", "Discussion_Imatge", "Discussion_Mediaòiqui", "Discussion_Utilisator", "Discussió", "Discutida_Ajuda", "Discutida_Categoria", "Discutida_Imatge", "Discutida_Mediaòiqui", "Discutida_Modèl", "Discutida_Utilisator", "Especial", "Event", "Event_talk", "Fitxer", "Fitxer_Discussió", "Image", "Image_talk", "Imatge", "Imatge_Discussió", "Media", "MediaWiki", "MediaWiki_Discussió", "Mediaòiqui", "Mòdul", "Mòdul_Discussió", "Plantilla", "Plantilla_Discussió", "Portal", "Portal_Discussió", "Tema", "TimedText", "TimedText_talk", "Usuari", "Usuari_Discussió", "Usuària", "Usuària_Discussió", "Utilisator", "Viquiprojecte", "Viquiprojecte_Discussió", "Viquipèdia", "Viquipèdia_Discussió", "WP", "Wikipedia", "Wikipedia_talk"),
        "id" to setOf("Acara", "Bantuan", "Bantuan_Pembicaraan", "Berkas", "Bicara", "Bicara_Pengguna", "Gambar", "Gambar_Pembicaraan", "Image", "Image_talk", "Istimewa", "Kategori", "Kategori_Pembicaraan", "MOS", "Media", "MediaWiki", "MediaWiki_Pembicaraan", "Modul", "Pembicaraan", "Pembicaraan_Acara", "Pembicaraan_Bantuan", "Pembicaraan_Berkas", "Pembicaraan_Gambar", "Pembicaraan_Kategori", "Pembicaraan_MOS", "Pembicaraan_MediaWiki", "Pembicaraan_Modul", "Pembicaraan_Pengguna", "Pembicaraan_Portal", "Pembicaraan_Story", "Pembicaraan_Templat", "Pembicaraan_Wikipedia", "Pengguna", "Portal", "Story", "Templat", "Templat_Pembicaraan", "TimedText", "TimedText_talk", "Topik", "WP", "Wikipedia", "Wikipedia_talk"),
        "fi" to setOf("Aihe", "Event", "Event_talk", "Image", "Image_talk", "Järjestelmäviesti", "Keskustelu", "Keskustelu_Wikipediasta", "Keskustelu_järjestelmäviestistä", "Keskustelu_kirjasta", "Keskustelu_kuvasta", "Keskustelu_käyttäjästä", "Keskustelu_luokasta", "Keskustelu_mallineesta", "Keskustelu_metasivusta", "Keskustelu_moduulista", "Keskustelu_ohjeesta", "Keskustelu_teemasivusta", "Keskustelu_tiedostosta", "Keskustelu_wikiprojektista", "Kirja", "Kuva", "Käyttäjä", "Luokka", "Malline", "Media", "Metasivu", "Moduuli", "Ohje", "Teemasivu", "Tiedosto", "TimedText", "TimedText_talk", "Toiminnot", "WP", "Wikipedia", "Wikipedia_talk", "Wikiprojekti"),
        "da" to setOf("Artikeldata", "Artikeldatadiskussion", "Billeddiskussion", "Billede", "Bruger", "Brugerdiskussion", "Diskussion", "Event", "Event_talk", "Fil", "Fildiskussion", "Hjælp", "Hjælp-diskussion", "Image", "Image_talk", "Kategori", "Kategoridiskussion", "Media", "MediaWiki", "MediaWiki-diskussion", "Modul", "Moduldiskussion", "Portal", "Portal_diskussion", "Portaldiskussion", "Skabelon", "Skabelondiskussion", "Speciel", "TimedText", "TimedText_talk", "WP", "Wikipedia", "Wikipedia-diskussion", "Wikipedia_talk"),
    )
}
