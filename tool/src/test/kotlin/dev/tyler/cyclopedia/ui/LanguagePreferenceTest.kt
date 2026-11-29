package dev.tyler.cyclopedia.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.tyler.cyclopedia.lang.WikiLanguage
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LanguagePreferenceTest {

    private val key = stringPreferencesKey("languageCode")
    private val de = WikiLanguage.byCode("de")!!
    private val fr = WikiLanguage.byCode("fr")!!

    private class FakeStore(initial: Preferences) : DataStore<Preferences> {
        val flow = MutableStateFlow(initial)
        override val data: Flow<Preferences> get() = flow
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(flow.value)
            flow.value = next
            return next
        }
    }

    private fun preference(store: DataStore<Preferences>) =
        LanguagePreference(CoroutineScope(Dispatchers.Unconfined), store)

    @Test
    fun `seeds from the stored language and reports it is ready`() {
        val pref = preference(FakeStore(preferencesOf(key to "de")))
        assertEquals(de, pref.value.value)
        assertTrue(pref.ready.value, "the stored choice has been read")
    }

    @Test
    fun `nothing stored, or a language no longer shipped, reads as English`() {
        assertEquals(WikiLanguage.EN, preference(FakeStore(preferencesOf())).value.value)
        assertEquals(WikiLanguage.EN, preference(FakeStore(preferencesOf(key to "ru"))).value.value)
    }

    @Test
    fun `a choice reaches disk and survives a later unrelated write`() {
        val store = FakeStore(preferencesOf(key to "en"))
        val pref = preference(store)
        pref.set(fr)
        assertEquals("fr", store.flow.value[key])
        // The text-size key shares the file; its writes re-emit the whole file.
        store.flow.value = preferencesOf(key to "fr", intPreferencesKey("textScalePercent") to 120)
        assertEquals(fr, pref.value.value)
    }

    @Test
    fun `a stale disk emission never moves a language the reader just picked`() {
        val store = FakeStore(preferencesOf(key to "en"))
        val pref = preference(store)
        pref.set(de)
        store.flow.value = preferencesOf(key to "en") // a late echo
        assertEquals(de, pref.value.value)
    }

    @Test
    fun `unreadable prefs fall back to English and never crash`() {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("corrupt") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("corrupt")
        }
        val pref = preference(broken)
        assertEquals(WikiLanguage.EN, pref.value.value)
        assertTrue(pref.ready.value, "a failed read still lets the screen draw")
        pref.set(de) // the failed write is swallowed; the choice holds in memory
        assertEquals(de, pref.value.value)
    }
}
