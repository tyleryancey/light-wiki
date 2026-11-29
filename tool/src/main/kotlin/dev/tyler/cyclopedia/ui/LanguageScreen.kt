package dev.tyler.cyclopedia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage

/** The chooser holds no state of its own; `LightScreen` requires a view model type. */
class LanguageViewModel(val current: WikiLanguage) : LightViewModel<WikiLanguage>()

/**
 * The reading-language chooser: the fourteen wikis by their own names, tap
 * to pick and return. No checkmark column, as in every shipped Light tool:
 * the calling row — the Search badge — already shows the active value.
 * Finite by construction, and the language list is the only thing on it.
 */
class LanguageScreen(sealedActivity: SealedLightActivity) :
    LightScreen<WikiLanguage, LanguageViewModel>(sealedActivity) {

    override val viewModelClass: Class<LanguageViewModel> get() = LanguageViewModel::class.java

    override fun createViewModel(): LanguageViewModel =
        LanguageViewModel(CyclopediaGraph.languagePreference(lightContext.dataStore).value.value)

    @Composable
    override fun Content() {
        CompositionLocalProvider(LocalStrings provides Strings.of(viewModel.current)) { Chooser() }
    }

    @Composable
    private fun Chooser() {
        val themeColors by LightThemeController.colors.collectAsState()
        val strings = LocalStrings.current
        // One pick per visit, shared by every row: two fingers on two rows
        // land in the same frame, and goBack pops whatever is current.
        var picked by remember { mutableStateOf(false) }

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(
                        icon = LightIcons.BACK,
                        onClick = { goBack() },
                        contentDescription = strings.back,
                    ),
                    center = LightTopBarCenter.Text(strings.language),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(WikiLanguage.ALL, key = { it.code }) { entry ->
                        LightText(
                            text = entry.autonym,
                            variant = LightTextVariant.Copy,
                            modifier = Modifier
                                .fillMaxWidth()
                                // Heard as selected by a screen reader; seen on the badge.
                                .semantics { selected = entry == viewModel.current }
                                .lightClickable {
                                    if (!picked) {
                                        picked = true
                                        goBack(entry)
                                    }
                                }
                                .padding(horizontal = 1f.gridUnitsAsDp())
                                .padding(vertical = 0.5f.gridUnitsAsDp()),
                        )
                    }
                }
            }
        }
    }
}
