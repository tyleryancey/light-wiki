package dev.tyler.cyclopedia.lang

import dev.tyler.cyclopedia.model.OmissionKind
import dev.tyler.cyclopedia.model.Omissions
import dev.tyler.cyclopedia.model.Omitted
import dev.tyler.cyclopedia.pipeline.friendlyErrorMessage
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StringsTest {

    private fun lang(code: String) = WikiLanguage.byCode(code)!!

    @Test
    fun `every shipped language has its own row`() {
        assertEquals(WikiLanguage.ALL.map { it.code }.toSet(), Strings.codes, "a missing row falls back to English unseen")
    }

    @Test
    fun `no string in any row is blank`() {
        for (language in WikiLanguage.ALL) {
            for ((name, value) in Strings.of(language).all()) {
                assertTrue(value.isNotBlank(), "${language.code}.$name is blank")
            }
        }
    }

    @Test
    fun `templates keep their placeholders in every language`() {
        for (language in WikiLanguage.ALL) {
            val s = Strings.of(language)
            val code = language.code
            assertTrue("{1}" in s.pageOf && "{2}" in s.pageOf, "$code pageOf")
            for ((name, t) in listOf("play" to s.play, "pause" to s.pause, "marked" to s.marked,
                "sectionNamed" to s.omissions.sectionNamed, "sectionsNamed" to s.omissions.sectionsNamed,
                "sidebarNamed" to s.omissions.sidebarNamed, "sidebarsNamed" to s.omissions.sidebarsNamed)) {
                assertTrue("{1}" in t, "$code.$name lost its {1}")
            }
            for ((name, value) in s.omissions.all()) {
                if (name.endsWith(".other") || name.endsWith(".few")) assertTrue("{n}" in value, "$code.$name lost its {n}")
                if (name.endsWith(".one")) assertTrue("{n}" !in value, "$code.$name: a single one is not counted")
            }
        }
    }

    @Test
    fun `English is the v1 copy, unchanged`() {
        val en = Strings.EN
        assertEquals("Can't reach Wikipedia. Check your connection.", en.errorOffline)
        assertEquals("[equation not shown]", en.inlineEquationNotShown)
        assertEquals("Equation not shown: it is too complex to display here.", en.equationNotShown)
        assertEquals("Map data © OpenStreetMap contributors", en.mapCredit)
        assertEquals("(Top)", en.top)
        assertEquals("Look something up on Wikipedia.", en.idleHint)
        assertEquals(
            listOf("The See also, References and External links sections aren't shown in this reader."),
            Omissions.lines(listOf("See also", "References", "External links").map { Omitted(OmissionKind.SECTION, it) }),
        )
    }

    @Test
    fun `no translated row leaks English copy`() {
        val mustTranslate: (Strings) -> List<Pair<String, String>> = { s ->
            listOf(
                "errorOffline" to s.errorOffline, "errorTimeout" to s.errorTimeout, "errorNetwork" to s.errorNetwork,
                "errorUnknown" to s.errorUnknown, "idleHint" to s.idleHint, "noResults" to s.noResults,
                "loading" to s.loading, "back" to s.back, "contents" to s.contents, "top" to s.top,
                "equationNotShown" to s.equationNotShown, "equation" to s.equation, "mapCredit" to s.mapCredit,
                "pictureFailed" to s.pictureFailed, "other" to s.omissions.other,
                "navboxes.one" to s.omissions.navboxes.one,
            )
        }
        val english = mustTranslate(Strings.EN).toMap()
        for (language in WikiLanguage.ALL) {
            if (language.code == "en" || language.code == "simple") continue
            for ((name, value) in mustTranslate(Strings.of(language))) {
                assertNotEquals(english.getValue(name), value, "${language.code}.$name is still English")
            }
        }
    }

    @Test
    fun `Polish counts take the few form for 2 to 4 and the many form otherwise`() {
        val few = listOf(2, 3, 4, 22, 23, 24, 32, 102)
        val many = listOf(5, 9, 11, 12, 13, 14, 15, 20, 21, 25, 111, 112)
        for (n in few) assertEquals(Plural.Category.FEW, Plural.POLISH.category(n), "$n")
        for (n in many) assertEquals(Plural.Category.OTHER, Plural.POLISH.category(n), "$n")
        val pl = Strings.of(lang("pl"))
        fun boxes(n: Int) = Omissions.lines(List(n) { Omitted(OmissionKind.NAVBOX) }, pl).single()
        assertEquals("Jeden szablon nawigacyjny nie jest tu wyświetlany.", boxes(1))
        assertEquals("3 szablony nawigacyjne nie są tu wyświetlane.", boxes(3))
        assertEquals("5 szablonów nawigacyjnych nie jest tu wyświetlanych.", boxes(5))
        assertEquals("12 szablonów nawigacyjnych nie jest tu wyświetlanych.", boxes(12))
        assertEquals("22 szablony nawigacyjne nie są tu wyświetlane.", boxes(22))
    }

    @Test
    fun `section names are quoted and joined in each language's own way`() {
        val sections = listOf("Siehe auch", "Weblinks", "Einzelnachweise").map { Omitted(OmissionKind.SECTION, it) }
        assertEquals(
            listOf("Die Abschnitte „Siehe auch“, „Weblinks“ und „Einzelnachweise“ werden hier nicht angezeigt."),
            Omissions.lines(sections, Strings.of(lang("de"))),
        )
        assertEquals(
            listOf("La section « Voir aussi » n’est pas affichée ici."),
            Omissions.lines(listOf(Omitted(OmissionKind.SECTION, "Voir aussi")), Strings.of(lang("fr"))),
        )
        assertEquals(
            listOf("Osioita ”Lähteet” ja ”Aiheesta muualla” ei näytetä tässä."),
            Omissions.lines(listOf("Lähteet", "Aiheesta muualla").map { Omitted(OmissionKind.SECTION, it) }, Strings.of(lang("fi"))),
        )
    }

    @Test
    fun `fill replaces each numbered placeholder`() {
        val de = Strings.of(lang("de"))
        assertEquals("3 von 7", de.fill(de.pageOf, "3", "7"))
        assertEquals("Mercury abspielen", de.fill(de.play, "Mercury"))
    }

    @Test
    fun `error copy is worded in the reading language`() {
        assertEquals(
            "Wikipedia ist nicht erreichbar. Prüfe deine Verbindung.",
            friendlyErrorMessage(UnknownHostException("x"), Strings.of(lang("de"))),
        )
        assertEquals(Strings.EN.errorOffline, friendlyErrorMessage(UnknownHostException("x")))
    }

    @Test
    fun `wikis that say Wikipedia differently are named their own way`() {
        assertTrue("Wikipédia" in Strings.of(lang("fr")).searchPlaceholder)
        assertTrue("Wikipédia" in Strings.of(lang("pt")).searchPlaceholder)
        assertTrue("Viquipèdia" in Strings.of(lang("ca")).searchPlaceholder)
    }
}
