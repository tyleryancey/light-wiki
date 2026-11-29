package dev.tyler.wiki.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals

/** Whether the scroll wheel pages the article (on) or is left to LightOS's brightness (off). */
class WheelPreferenceTest {

    private val key = booleanPreferencesKey("wheelPagesArticle")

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
        WheelPreference(CoroutineScope(Dispatchers.Unconfined), store)

    @Test
    fun `the wheel pages articles until the reader turns it off`() {
        assertEquals(true, preference(FakeStore(emptyPreferences())).value.value)
    }

    @Test
    fun `seeds from the stored choice`() {
        assertEquals(false, preference(FakeStore(preferencesOf(key to false))).value.value)
    }

    @Test
    fun `the reader's choice reaches disk`() {
        val store = FakeStore(emptyPreferences())
        val pref = preference(store)
        pref.set(false)
        assertEquals(false, pref.value.value)
        assertEquals(false, store.flow.value[key])
    }
}
