package dev.tyler.cyclopedia.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The A/A one-frame bounce: the old view model kept collecting the DataStore,
 * so the echo of an earlier tap's write could land after a later tap and
 * snap the text back one step for a frame. The scale is now read from disk
 * once and only ever moved by the reader.
 */
class ScalePreferenceTest {

    private val key = intPreferencesKey("textScalePercent")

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
        ScalePreference(CoroutineScope(Dispatchers.Unconfined), store)

    @Test
    fun `seeds from the stored value`() {
        assertEquals(130, preference(FakeStore(preferencesOf(key to 130))).value.value)
    }

    @Test
    fun `a stale disk emission never moves a value the reader just set`() {
        val store = FakeStore(preferencesOf(key to 100))
        val pref = preference(store)
        pref.set(110)
        pref.set(120)
        store.flow.value = preferencesOf(key to 110) // a late echo of the first tap
        assertEquals(120, pref.value.value)
    }

    @Test
    fun `the newest value is what reaches disk`() {
        val store = FakeStore(preferencesOf(key to 100))
        val pref = preference(store)
        pref.set(110)
        pref.set(120)
        assertEquals(120, store.flow.value[key])
    }

    @Test
    fun `unreadable prefs leave the default and never crash`() {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("corrupt") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("corrupt")
        }
        val pref = preference(broken)
        assertEquals(80, pref.value.value)
        pref.set(90) // the failed write is swallowed; the reader keeps their size
        assertEquals(90, pref.value.value)
    }

    @Test
    fun `out-of-range stored values clamp`() {
        assertEquals(180, preference(FakeStore(preferencesOf(key to 500))).value.value)
        assertEquals(80, preference(FakeStore(preferencesOf(key to 10))).value.value)
    }
}
