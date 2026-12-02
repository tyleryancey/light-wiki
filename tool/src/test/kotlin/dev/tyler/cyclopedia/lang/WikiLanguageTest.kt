package dev.tyler.cyclopedia.lang

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiLanguageTest {

    @Test
    fun `slate is the fourteen languages the LP3 keyboard can type`() {
        assertEquals(
            listOf("en", "simple", "de", "fr", "sv", "nl", "es", "it", "pl", "pt", "ca", "id", "fi", "da"),
            WikiLanguage.ALL.map { it.code },
            "the slate is fixed by what EnShared.extendedCharMapping can spell",
        )
    }

    @Test
    fun `every host is a wikipedia org subdomain derived from the code`() {
        for (language in WikiLanguage.ALL) {
            assertEquals("${language.code}.wikipedia.org", language.host, "host for ${language.code}")
        }
    }

    @Test
    fun `badges are short enough for a top bar button`() {
        for (language in WikiLanguage.ALL) {
            assertTrue(language.badge.length <= 3, "${language.code} badge '${language.badge}' is too wide")
            assertEquals(language.badge, language.badge.uppercase(), "${language.code} badge must be uppercase")
        }
        assertEquals("SMP", WikiLanguage.byCode("simple")?.badge, "SIMPLE will not fit; SMP does")
        assertEquals("EN", WikiLanguage.EN.badge, "English badge")
    }

    @Test
    fun `byCode resolves known codes and rejects everything else`() {
        assertEquals(WikiLanguage.EN, WikiLanguage.byCode("en"), "en resolves")
        assertEquals("Deutsch", WikiLanguage.byCode("de")?.autonym, "de resolves to its autonym")
        assertNull(WikiLanguage.byCode("ru"), "an unshipped language must not resolve")
        assertNull(WikiLanguage.byCode(null), "a null stored preference must not resolve")
        assertNull(WikiLanguage.byCode(""), "an empty stored preference must not resolve")
    }

    @Test
    fun `codes and badges are unique`() {
        assertEquals(WikiLanguage.ALL.size, WikiLanguage.ALL.map { it.code }.toSet().size, "codes unique")
        assertEquals(WikiLanguage.ALL.size, WikiLanguage.ALL.map { it.badge }.toSet().size, "badges unique")
    }
}
