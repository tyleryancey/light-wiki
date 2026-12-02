package dev.tyler.cyclopedia.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.tyler.cyclopedia.lang.WikiLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The reading language, process-scoped — the wiki every search asks and the
 * language every screen speaks. The tool's second and last stored value,
 * beside the text size: a display preference, never a record of what was
 * read. Same shape as [ScalePreference]: read from disk once, then moved
 * only by the reader, so a late echo of the shared file cannot undo a pick.
 */
class LanguagePreference(
    private val scope: CoroutineScope,
    private val store: DataStore<Preferences>,
) {
    private val _value = MutableStateFlow(WikiLanguage.EN)
    val value: StateFlow<WikiLanguage> = _value.asStateFlow()

    private val _ready = MutableStateFlow(false)

    /** True once the stored choice has been read (or found unreadable) — until then Search draws nothing, not English. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    @Volatile private var touched = false
    private val writeLock = Mutex()

    init {
        scope.launch {
            val stored = try {
                store.data.first()[KEY]
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // unreadable prefs → English, never a crash
            }
            if (!touched) _value.value = WikiLanguage.byCode(stored) ?: WikiLanguage.EN
            _ready.value = true
        }
    }

    fun set(language: WikiLanguage) {
        touched = true
        _value.value = language
        _ready.value = true
        scope.launch {
            writeLock.withLock {
                try {
                    store.edit { it[KEY] = _value.value.code }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed persist must never crash reading; the choice stays in memory.
                }
            }
        }
    }

    companion object {
        val KEY = stringPreferencesKey("languageCode")
    }
}
