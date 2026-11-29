package dev.tyler.cyclopedia.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.tyler.cyclopedia.data.KtorWikiApi
import dev.tyler.cyclopedia.data.WikiRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-scoped service graph — one client, one repository, shared by all screens. */
object CyclopediaGraph {
    val repository: WikiRepository by lazy { WikiRepository(KtorWikiApi()) }

    /**
     * Process-lifetime scope for writes that must outlive a screen's
     * ViewModel (e.g. persisting the A/A pref while the user backs out —
     * viewModelScope is cancelled on pop, dropping the edit).
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var scale: ScalePreference? = null
    @Volatile private var language: LanguagePreference? = null

    /**
     * The one A/A preference for the process. The SDK hands a DataStore to
     * screens, not to singletons, so the first article screen supplies it.
     */
    @Synchronized
    fun scalePreference(store: DataStore<Preferences>): ScalePreference =
        scale ?: ScalePreference(appScope, store).also { scale = it }

    /** The one reading-language preference for the process; Search, the first screen, supplies the store. */
    @Synchronized
    fun languagePreference(store: DataStore<Preferences>): LanguagePreference =
        language ?: LanguagePreference(appScope, store).also { language = it }
}
