package dev.tyler.wiki.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
 * Whether turning the scroll wheel pages through an article (on, the
 * default) or is left to LightOS, which adjusts brightness with it (off).
 * Process-scoped and read from disk once, like [ScalePreference]; writes
 * are serialized and carry the newest value.
 */
class WheelPreference(
    private val scope: CoroutineScope,
    private val store: DataStore<Preferences>,
) {
    private val _value = MutableStateFlow(DEFAULT)
    val value: StateFlow<Boolean> = _value.asStateFlow()

    @Volatile private var touched = false
    private val writeLock = Mutex()

    init {
        scope.launch {
            val stored = try {
                store.data.first()[KEY]
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null // unreadable prefs → the default, never a crash
            }
            if (stored != null && !touched) _value.value = stored
        }
    }

    fun set(on: Boolean) {
        touched = true
        _value.value = on
        scope.launch {
            writeLock.withLock {
                try {
                    store.edit { it[KEY] = _value.value }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A failed persist keeps the choice for this session only.
                }
            }
        }
    }

    companion object {
        const val DEFAULT = true
        val KEY = booleanPreferencesKey("wheelPagesArticle")
    }
}
