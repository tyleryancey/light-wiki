package dev.tyler.cyclopedia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.audio.DefaultLightAudio
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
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
import androidx.compose.runtime.CompositionLocalProvider
import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.model.ArticleDocument
import dev.tyler.cyclopedia.pipeline.friendlyErrorMessage
import dev.tyler.cyclopedia.model.Block
import dev.tyler.cyclopedia.ui.render.ArticleAudio
import dev.tyler.cyclopedia.ui.render.ArticleTypography
import dev.tyler.cyclopedia.ui.render.BlockRenderer
import dev.tyler.cyclopedia.ui.render.Images
import dev.tyler.cyclopedia.ui.render.RenderPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where a tapped hatnote link leads: the chooser for an ambiguous title, else the article. */
sealed interface LinkTarget {
    data class Chooser(val title: String) : LinkTarget
    data class Article(val title: String) : LinkTarget
}

class ArticleViewModel(
    private val language: WikiLanguage,
    private val title: String,
    private val scale: ScalePreference,
) : LoadableViewModel<ArticleDocument>() {

    /** Read from disk once per process, then moved only by the reader — no echo, no jump. */
    val scalePercent: StateFlow<Int> = scale.value

    init {
        load()
    }

    override suspend fun fetch(): ArticleDocument = CyclopediaGraph.repository.article(language, title)

    fun increaseScale() = scale.set(ArticleTypography.stepUp(scalePercent.value))

    fun decreaseScale() = scale.set(ArticleTypography.stepDown(scalePercent.value))

    private val _linkTarget = MutableStateFlow<LinkTarget?>(null)
    val linkTarget: StateFlow<LinkTarget?> = _linkTarget.asStateFlow()
    private var resolving = false

    /**
     * A hatnote link was tapped: ask whether [target] is a disambiguation page
     * (cached), then hand the screen where to go. If the check fails the
     * article opens anyway and shows its own error and retry. One at a time.
     */
    fun openLink(target: String) {
        if (resolving || _linkTarget.value != null) return
        resolving = true
        viewModelScope.launch {
            val chooser = try {
                CyclopediaGraph.repository.isDisambiguation(language, target)
            } catch (e: CancellationException) {
                resolving = false
                throw e
            } catch (_: Exception) {
                false
            }
            _linkTarget.value = if (chooser) LinkTarget.Chooser(target) else LinkTarget.Article(target)
            resolving = false
        }
    }

    fun linkConsumed() {
        _linkTarget.value = null
    }
}

/** Full-screen overlays stacked over the article; at most one at a time. */
private sealed interface ArticleOverlay {
    data object Contents : ArticleOverlay
    data class Zoom(val start: Int) : ArticleOverlay
}

/**
 * One finite article from [language]'s wiki; the screen ends where the
 * article ends. Its hatnote links stay on the same wiki.
 */
class ArticleScreen(
    sealedActivity: SealedLightActivity,
    private val language: WikiLanguage,
    private val title: String,
) : LightScreen<Unit, ArticleViewModel>(sealedActivity) {

    override val viewModelClass: Class<ArticleViewModel> get() = ArticleViewModel::class.java

    /** Recordings play only while this article is on screen, and only after a tap. */
    private val audio = ArticleAudio(DefaultLightAudio(sealedActivity))

    /** Held by the screen, not the composition: back from a linked page returns to the same place. */
    private val listState = LazyListState()

    override fun createViewModel(): ArticleViewModel {
        Images.initDiskCache(lightContext.filesDir) // before any image load — idempotent
        return ArticleViewModel(language, title, CyclopediaGraph.scalePreference(lightContext.dataStore))
    }

    override fun willHide() {
        super.willHide()
        audio.pause()
    }

    override fun onAppPause() {
        super.onAppPause()
        audio.pause()
    }

    override fun onScreenDestroy() {
        super.onScreenDestroy()
        audio.release()
    }

    /**
     * The SDK draws every screen at one call site, unkeyed, so an article
     * opened from another article's hatnote would inherit the first one's
     * remembered state — and its list would come back at the wrong place.
     * Keying on this screen gives each article its own composition.
     */
    @Composable
    override fun Content() {
        key(this) {
            CompositionLocalProvider(LocalStrings provides Strings.of(language)) { Article() }
        }
    }

    @Composable
    private fun Article() {
        val themeColors by LightThemeController.colors.collectAsState()
        val mode by viewModel.mode.collectAsState()
        val scale by viewModel.scalePercent.collectAsState()
        val audioState by audio.state.collectAsState()
        val strings = LocalStrings.current

        val scope = rememberCoroutineScope()
        var overlay by remember { mutableStateOf<ArticleOverlay?>(null) }
        val linkTarget by viewModel.linkTarget.collectAsState()

        LaunchedEffect(linkTarget) {
            when (val target = linkTarget) {
                is LinkTarget.Chooser -> {
                    viewModel.linkConsumed()
                    navigateTo({ activity -> DisambiguationScreen(activity, language, target.title) })
                }
                is LinkTarget.Article -> {
                    viewModel.linkConsumed()
                    navigateTo({ activity -> ArticleScreen(activity, language, target.title) })
                }
                null -> Unit
            }
        }

        val document = (mode as? LoadableViewModel.Mode.Loaded)?.value
        val items = remember(document) { document?.let { RenderPlan.items(it.blocks) } ?: emptyList() }
        val headings = remember(document) { document?.let { RenderPlan.headings(it.blocks) } ?: emptyList() }

        LightTheme(colors = themeColors) {
            val glyphStyle = LightThemeTokens.typography.button.copy(color = LightThemeTokens.colors.content)
            val smaller = rememberGlyphPainter("a", glyphStyle)
            val larger = rememberGlyphPainter("A", glyphStyle)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    LightTopBar(
                        leftButton = LightBarButton.LightIcon(
                            icon = LightIcons.BACK,
                            onClick = { goBack() },
                            contentDescription = strings.back,
                        ),
                        // Tapping the title returns to the top of the article.
                        center = LightTopBarCenter.Text(title, onClick = { scope.launch { listState.scrollToItem(0) } }),
                        rightButton = if (headings.isNotEmpty()) {
                            LightBarButton.LightIcon(
                                icon = LightIcons.LIST,
                                onClick = { overlay = ArticleOverlay.Contents },
                                contentDescription = strings.contents,
                            )
                        } else {
                            null
                        },
                        modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                    )
                    when (val m = mode) {
                        is LoadableViewModel.Mode.Loading -> StatusLine(strings.loading)

                        is LoadableViewModel.Mode.Error ->
                            ErrorRetry(friendlyErrorMessage(m.cause, strings)) { viewModel.load() }

                        is LoadableViewModel.Mode.Loaded -> {
                            BlockRenderer(
                                blocks = m.value.blocks,
                                items = items,
                                scalePercent = scale,
                                listState = listState,
                                audioState = audioState,
                                onImageTap = { figure ->
                                    val start = m.value.figures.indexOf(figure)
                                    if (start >= 0) overlay = ArticleOverlay.Zoom(start)
                                },
                                onAudioTap = audio::toggle,
                                onLinkTap = viewModel::openLink,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            )
                            LightBottomBar(
                                items = listOf(
                                    LightBarButton.Icon(
                                        painter = smaller,
                                        contentDescription = strings.smallerText,
                                        onClick = viewModel::decreaseScale,
                                    ),
                                    LightBarButton.Icon(
                                        painter = larger,
                                        contentDescription = strings.largerText,
                                        onClick = viewModel::increaseScale,
                                    ),
                                ),
                            )
                        }
                    }
                }

                when (val o = overlay) {
                    is ArticleOverlay.Contents -> ContentsOverlay(
                        headings = headings,
                        onSelect = { blockIndex ->
                            // Screen-scoped launch: closing the overlay must not
                            // cancel the scroll mid-flight.
                            scope.launch { listState.scrollToItem(RenderPlan.lazyIndexOf(items, blockIndex)) }
                            overlay = null
                        },
                        onTop = {
                            scope.launch { listState.scrollToItem(0) }
                            overlay = null
                        },
                        onClose = { overlay = null },
                    )
                    is ArticleOverlay.Zoom -> ZoomOverlay(
                        figures = document?.figures ?: emptyList(),
                        start = o.start,
                        onClose = { overlay = null },
                    )
                    null -> Unit
                }
            }
        }
    }
}

/** The article's own headings as a jump list — finite by construction. */
@Composable
private fun ContentsOverlay(
    headings: List<Pair<Int, Block.Heading>>,
    onSelect: (Int) -> Unit,
    onTop: () -> Unit,
    onClose: () -> Unit,
) {
    val strings = LocalStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightThemeTokens.colors.background),
    ) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(
                icon = LightIcons.BACK,
                onClick = onClose,
                contentDescription = strings.closeContents,
            ),
            center = LightTopBarCenter.Text(strings.contents),
            modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // "(Top)", as Wikipedia's own contents begins (in its words): back to the lead.
            item(key = "top") {
                LightText(
                    text = strings.top,
                    variant = LightTextVariant.Copy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .lightClickable(onClick = onTop)
                        .padding(horizontal = 1f.gridUnitsAsDp())
                        .padding(top = 0.45f.gridUnitsAsDp(), bottom = 0.45f.gridUnitsAsDp()),
                )
            }
            items(headings.size, key = { it }) { i ->
                val (blockIndex, heading) = headings[i]
                LightText(
                    text = heading.text,
                    variant = if (heading.level == 2) LightTextVariant.Copy else LightTextVariant.Detail,
                    modifier = Modifier
                        .fillMaxWidth()
                        .lightClickable { onSelect(blockIndex) }
                        .padding(horizontal = 1f.gridUnitsAsDp())
                        .padding(
                            start = (minOf(heading.level - 2, 3) * 1.2f).gridUnitsAsDp(),
                            top = 0.45f.gridUnitsAsDp(),
                            bottom = 0.45f.gridUnitsAsDp(),
                        ),
                )
            }
        }
    }
}
