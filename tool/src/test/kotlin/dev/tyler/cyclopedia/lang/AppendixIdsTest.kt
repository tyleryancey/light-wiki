package dev.tyler.cyclopedia.lang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppendixIdsTest {

    @Test
    fun `every shipped language has a non-empty table`() {
        for (language in WikiLanguage.ALL) {
            assertTrue(
                AppendixIds.forLanguage(language).isNotEmpty(),
                "${language.code} has no appendix ids — its sections would render as body copy",
            )
        }
    }

    @Test
    fun `harvested German ids are present`() {
        val ids = AppendixIds.forLanguage(WikiLanguage.byCode("de")!!)
        for (id in listOf("Einzelnachweise", "Weblinks", "Literatur", "Siehe_auch")) {
            assertTrue(id in ids, "de is missing $id (harvested 8/8, 8/8, 8/8, 6/8 on 2026-07-30)")
        }
    }

    @Test
    fun `simple English uses its own section names, not the English ones`() {
        val ids = AppendixIds.forLanguage(WikiLanguage.byCode("simple")!!)
        assertTrue("Related_pages" in ids, "simple's See-also equivalent")
        assertTrue("Other_websites" in ids, "simple's External-links equivalent")
        assertTrue("References" in ids, "simple shares this one with en")
    }

    @Test
    fun `English set is unchanged by the move into the table`() {
        assertEquals(
            setOf(
                "See_also", "References", "External_links", "Further_reading",
                "Citations", "General_and_cited_sources", "Works_cited",
                "Notes_and_references", "References_and_notes", "Notes_and_citations",
                "Citations_and_notes", "Notes_and_sources", "Sources_and_notes",
            ),
            AppendixIds.forLanguage(WikiLanguage.EN),
            "moving the English set into the table must not change behaviour",
        )
    }

    @Test
    fun `English keeps Bibliography and Sources, which are content on enwiki`() {
        val ids = AppendixIds.forLanguage(WikiLanguage.EN)
        assertTrue("Bibliography" !in ids, "an author's own works list (v1.1)")
        assertTrue("Sources" !in ids, "a river's headwaters section")
    }

    @Test
    fun `Simple English keeps Sources too, for the same reason`() {
        // simple reuses English headings, so the same ambiguity holds — and an
        // ambiguous id stays out (rendering-exclusions §1).
        assertTrue("Sources" !in AppendixIds.forLanguage(WikiLanguage.byCode("simple")!!))
    }

    @Test
    fun `no language drops its explanatory-note section`() {
        // Citations and explanatory notes both render as ol.references, so the
        // heading id is the only signal — and getting this backwards deletes
        // prose the article's authors wrote. `it` is the deliberate exception:
        // on Italian Wikipedia "Note" IS the citation section by convention.
        val noteEquivalents = mapOf(
            "en" to listOf("Notes", "Footnotes"), "simple" to listOf("Notes"),
            "de" to listOf("Anmerkungen", "Fußnoten"),
            "fr" to listOf("Notes"), // plain Notes only — Notes_et_références IS dropped
            "es" to listOf("Notas"),
            "nl" to listOf("Noten"), "pl" to listOf("Uwagi"),
            "pt" to listOf("Notas"), "sv" to listOf("Noter"),
            "ca" to listOf("Notes"), "id" to listOf("Catatan"),
            "fi" to listOf("Huomautuksia"), "da" to listOf("Noter"),
        )
        for ((code, notes) in noteEquivalents) {
            val ids = AppendixIds.forLanguage(WikiLanguage.byCode(code)!!)
            for (note in notes) {
                assertTrue(note !in ids, "$code must keep '$note' — explanatory notes are content")
            }
        }
    }

    @Test
    fun `ids use underscores, never spaces`() {
        for (language in WikiLanguage.ALL) {
            for (id in AppendixIds.forLanguage(language)) {
                assertTrue(' ' !in id, "${language.code}: '$id' must use underscores — MediaWiki anchors do")
            }
        }
    }

    @Test
    fun `the table has its own row for every shipped language`() {
        // forLanguage's English fallback is correct at runtime for an unknown
        // code, but it means a missing or mis-keyed row is invisible to every
        // other test here (they'd all silently read the English set instead).
        // This test reaches past the fallback to the table's own keys.
        assertEquals(
            WikiLanguage.ALL.map { it.code }.toSet(),
            AppendixIds.codes,
            "a missing row silently falls back to English",
        )
    }

    @Test
    fun `each remaining language is pinned by a distinctive harvested id`() {
        // en, de and simple already have positive assertions above. Each id
        // below appears in no other row, so this fails if a row is missing,
        // empty, or swapped with another language's content.
        val distinctiveIds = mapOf(
            "fr" to "Notes_et_références", "es" to "Véase_también",
            "it" to "Voci_correlate", "nl" to "Externe_links",
            "pl" to "Zobacz_też", "pt" to "Ligações_externas",
            "sv" to "Se_även", "ca" to "Enllaços_externs",
            "id" to "Lihat_pula", "fi" to "Aiheesta_muualla",
            "da" to "Eksterne_henvisninger",
        )
        for ((code, id) in distinctiveIds) {
            assertTrue(
                id in AppendixIds.forLanguage(WikiLanguage.byCode(code)!!),
                "$code is missing its distinctive id $id — row may be missing, empty, or swapped",
            )
        }
    }
}
