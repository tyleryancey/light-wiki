package dev.tyler.cyclopedia.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import dev.tyler.cyclopedia.ui.render.ArticleTypography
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
 * The A/A text size, process-scoped. Read from disk once; after that only
 * the reader moves it. (Collecting the DataStore continuously let the echo
 * of an earlier tap's write land after a later tap — a one-frame jump.)
 * Writes are serialized and always carry the newest value, so the last tap
 * is what survives a relaunch.
 */
class ScalePreference(
    private val scope: CoroutineScope,
    private val store: DataStore<Preferences>,
) {
    private val _value = MutableStateFlow(ArticleTypography.SCALE_DEFAULT)
    val value: StateFlow<Int> = _value.asStateFlow()

    @Volatile private var touched = false
    private val writeLock = Mutex()

    init {
        scope.launch {
            val stored = try {
                store.data.first()[KEY]
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // unreadable prefs → default size, never a crash
            }
            if (stored != null && !touched) _value.value = clamp(stored)
        }
    }

    fun set(value: Int) {
        touched = true
        _value.value = clamp(value)
        scope.launch {
            writeLock.withLock {
                try {
                    store.edit { it[KEY] = _value.value }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed persist must never crash reading; the size stays in memory.
                }
            }
        }
    }

    private fun clamp(value: Int) = value.coerceIn(ArticleTypography.SCALE_MIN, ArticleTypography.SCALE_MAX)

    companion object {
        val KEY = intPreferencesKey("textScalePercent")
    }
}
