package dev.tyler.cyclopedia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.rememberKeyboardOptions
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextField
import com.thelightphone.sdk.ui.LightTextInputEditor
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import dev.tyler.cyclopedia.data.SearchResult
import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.pipeline.friendlyErrorMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SearchViewModel(private val languagePreference: LanguagePreference) : LightViewModel<Unit>() {

    sealed interface Mode {
        data object Idle : Mode
        data object Input : Mode
        data object Loading : Mode
        data class Results(val results: List<SearchResult>) : Mode
        data object Empty : Mode
        /** [cause] is worded by the screen, in the reading language. */
        data class Error(val cause: Throwable) : Mode
    }

    sealed interface NavTarget {
        data class Chooser(val language: WikiLanguage, val title: String) : NavTarget
        data class Article(val language: WikiLanguage, val title: String) : NavTarget
    }

    val mode = MutableStateFlow<Mode>(Mode.Idle)
    val query = MutableStateFlow("")
    val inputSession = MutableStateFlow(0)
    val navTarget = MutableStateFlow<NavTarget?>(null)

    private val repository = CyclopediaGraph.repository

    /** The wiki every search asks, and the language the screen speaks. */
    val language: StateFlow<WikiLanguage> = languagePreference.value

    /** False only until the stored language has been read — the screen waits rather than flash English. */
    val ready: StateFlow<Boolean> = languagePreference.ready

    /** The last settled (non-Input, non-Loading) mode — what cancel returns to. */
    private var settled: Mode = Mode.Idle

    fun openInput() {
        if (mode.value is Mode.Loading) return // a select/search is in flight
        navTarget.value = null
        inputSession.value++
        mode.value = Mode.Input
    }

    fun cancelInput() {
        mode.value = settled
    }

    fun submit(text: CharSequence) {
        val q = text.toString().trim()
        if (q.isEmpty()) {
            query.value = ""
            settle(Mode.Idle)
            return
        }
        query.value = q
        runSearch()
    }

    fun retry() {
        if (query.value.isNotBlank()) runSearch() else settle(Mode.Idle)
    }

    private fun settle(m: Mode) {
        settled = m
        mode.value = m
    }

    private fun runSearch() {
        mode.value = Mode.Loading
        viewModelScope.launch {
            settle(
                try {
                    val results = repository.search(language.value, query.value)
                    if (results.isEmpty()) Mode.Empty else Mode.Results(results)
                } catch (e: Exception) {
                    Mode.Error(e)
                },
            )
        }
    }

    fun select(title: String) {
        if (mode.value is Mode.Loading) return // no double-select races
        mode.value = Mode.Loading
        val wiki = language.value
        viewModelScope.launch {
            try {
                val disambig = repository.isDisambiguation(wiki, title)
                navTarget.value = if (disambig) NavTarget.Chooser(wiki, title) else NavTarget.Article(wiki, title)
            } catch (e: Exception) {
                settle(Mode.Error(e))
            }
        }
    }

    fun navConsumed() {
        navTarget.value = null
        mode.value = settled
    }

    /**
     * A language was picked. A different one starts over — the old results
     * belong to the old wiki; the same one changes nothing. Only reachable
     * once the chooser has popped, and the badge is disabled while a search
     * is in flight, so no result from the old wiki can land afterwards.
     */
    fun pickLanguage(picked: WikiLanguage) {
        if (picked == language.value) return
        // Never change wikis under a running request (the badge is disabled
        // then too): the old wiki's answer would land on the new one.
        if (mode.value is Mode.Loading) return
        languagePreference.set(picked)
        clearSearch()
    }

    /** True while the language list is open, so a second tap in the same frame cannot push it twice. */
    private var choosingLanguage = false

    /** Whether to open the language list now; false when it is already opening. */
    fun beginChoosingLanguage(): Boolean {
        if (choosingLanguage) return false
        choosingLanguage = true
        return true
    }

    /** Search is showing again (the list popped, with or without a pick). */
    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        choosingLanguage = false
    }

    /** Clears the query and its results, returning to the idle hint state. */
    fun clearSearch() {
        if (mode.value is Mode.Loading) return // don't yank state mid-flight
        navTarget.value = null
        query.value = ""
        settle(Mode.Idle)
    }
}

@InitialScreen
class SearchScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, SearchViewModel>(sealedActivity) {

    override val viewModelClass: Class<SearchViewModel> get() = SearchViewModel::class.java

    override fun createViewModel(): SearchViewModel =
        SearchViewModel(CyclopediaGraph.languagePreference(lightContext.dataStore))

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val ready by viewModel.ready.collectAsState()
        val language by viewModel.language.collectAsState()
        if (!ready) {
            // The stored language is read in a few milliseconds; drawing
            // English first would flash the wrong words at a German reader.
            LightTheme(colors = themeColors) {
                Box(modifier = Modifier.fillMaxSize().background(LightThemeTokens.colors.background))
            }
            return
        }
        CompositionLocalProvider(LocalStrings provides Strings.of(language)) { Search(language) }
    }

    @Composable
    private fun Search(language: WikiLanguage) {
        val themeColors by LightThemeController.colors.collectAsState()
        val strings = LocalStrings.current
        val mode by viewModel.mode.collectAsState()
        val query by viewModel.query.collectAsState()
        val inputSession by viewModel.inputSession.collectAsState()
        val navTarget by viewModel.navTarget.collectAsState()
        // Fresh editor state per input session, prefilled with the current
        // query for refinement — survives screen recreation, unlike a single
        // remembered state (M4 review finding 4).
        val textFieldState = remember(inputSession) { TextFieldState(viewModel.query.value) }
        val keyboardOptionsFlow = rememberKeyboardOptions()

        LaunchedEffect(navTarget) {
            when (val target = navTarget) {
                is SearchViewModel.NavTarget.Chooser -> {
                    viewModel.navConsumed()
                    navigateTo({ activity -> DisambiguationScreen(activity, target.language, target.title) })
                }
                is SearchViewModel.NavTarget.Article -> {
                    viewModel.navConsumed()
                    navigateTo({ activity -> ArticleScreen(activity, target.language, target.title) })
                }
                null -> Unit
            }
        }

        LightTheme(colors = themeColors) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                when (val m = mode) {
                    is SearchViewModel.Mode.Input -> LightTextInputEditor(
                        // Which wiki is being searched, said where the typing happens.
                        title = "${strings.search} — ${language.autonym}",
                        editorKey = inputSession,
                        keyboardOptionsFlow = keyboardOptionsFlow,
                        state = textFieldState,
                        onSubmit = viewModel::submit,
                        onBack = viewModel::cancelInput,
                        submitIcon = LightIcons.SEARCH,
                        singleLine = true,
                        modifier = Modifier.fillMaxSize(),
                    )

                    is SearchViewModel.Mode.Idle -> SearchFrame(query, language, busy = false) {
                        StatusLine(strings.idleHint)
                    }

                    is SearchViewModel.Mode.Loading -> SearchFrame(query, language, busy = true) {
                        StatusLine(strings.searching)
                    }

                    is SearchViewModel.Mode.Empty -> SearchFrame(query, language, busy = false) {
                        StatusLine(strings.noResults)
                    }

                    is SearchViewModel.Mode.Error -> SearchFrame(query, language, busy = false) {
                        ErrorRetry(friendlyErrorMessage(m.cause, strings)) { viewModel.retry() }
                    }

                    is SearchViewModel.Mode.Results -> SearchFrame(query, language, busy = false) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(m.results) { result ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .lightClickable { viewModel.select(result.title) }
                                        .padding(horizontal = 1f.gridUnitsAsDp())
                                        .padding(vertical = 0.5f.gridUnitsAsDp()),
                                ) {
                                    LightText(text = result.title, variant = LightTextVariant.Copy)
                                    if (result.snippet.isNotBlank()) {
                                        LightText(
                                            text = result.snippet,
                                            variant = LightTextVariant.Detail,
                                            lighten = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SearchFrame(query: String, language: WikiLanguage, busy: Boolean, body: @Composable () -> Unit) {
        val strings = LocalStrings.current
        // A settled search (results/empty/error) gets a back chevron that
        // clears the query and its results — without it there is no way off
        // the results state, since Search is the initial screen.
        val clearable = query.isNotBlank()
        // The badge shows the reading language and opens the chooser — the
        // tool's one language control, so no settings screen. Drawn as an
        // icon, not a text button, because the bar's text buttons drop their
        // content description. Disabled mid-search, so a result from the old
        // wiki cannot land after the language changed.
        val badgeStyle = LightThemeTokens.typography.button.copy(color = LightThemeTokens.colors.content)
        val badge = rememberGlyphPainter(language.badge, badgeStyle)
        Column(modifier = Modifier.fillMaxSize()) {
            LightTopBar(
                leftButton = if (clearable) {
                    LightBarButton.LightIcon(
                        icon = LightIcons.BACK,
                        onClick = viewModel::clearSearch,
                        contentDescription = strings.clearSearch,
                    )
                } else {
                    null
                },
                center = LightTopBarCenter.Text("Cyclopedia"),
                rightButton = LightBarButton.Icon(
                    painter = badge,
                    contentDescription = "${strings.language}: ${language.autonym}",
                    enabled = !busy,
                    onClick = {
                        if (viewModel.beginChoosingLanguage()) {
                            navigateTo({ activity -> LanguageScreen(activity) }) { picked ->
                                viewModel.pickLanguage(picked)
                            }
                        }
                    },
                ),
                modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
            )
            LightTextField(
                label = strings.search,
                value = query,
                placeholder = strings.searchPlaceholder,
                onClick = viewModel::openInput,
                modifier = Modifier
                    .padding(horizontal = 1f.gridUnitsAsDp())
                    .padding(bottom = 1f.gridUnitsAsDp()),
            )
            body()
        }
    }
}
