package dev.tyler.wiki.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.tyler.wiki.data.KtorWikiApi
import dev.tyler.wiki.data.WikiRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Process-scoped service graph — one client, one repository, shared by all screens. */
object WikiGraph {
    val repository: WikiRepository by lazy { WikiRepository(KtorWikiApi()) }

    /**
     * Process-lifetime scope for writes that must outlive a screen's
     * ViewModel (e.g. persisting the A/A pref while the user backs out —
     * viewModelScope is cancelled on pop, dropping the edit).
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var scale: ScalePreference? = null

    /**
     * The one A/A preference for the process. The SDK hands a DataStore to
     * screens, not to singletons, so the first article screen supplies it.
     */
    @Synchronized
    fun scalePreference(store: DataStore<Preferences>): ScalePreference =
        scale ?: ScalePreference(appScope, store).also { scale = it }

    @Volatile private var wheel: WheelPreference? = null

    /** The one scroll-wheel preference for the process; supplied by whichever screen asks first. */
    @Synchronized
    fun wheelPreference(store: DataStore<Preferences>): WheelPreference =
        wheel ?: WheelPreference(appScope, store).also { wheel = it }
}
