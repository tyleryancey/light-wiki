package dev.tyler.wiki.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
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
import dev.tyler.wiki.model.ArticleDocument
import dev.tyler.wiki.model.Block
import dev.tyler.wiki.ui.render.ArticleAudio
import dev.tyler.wiki.ui.render.ArticleTypography
import dev.tyler.wiki.ui.render.BlockRenderer
import dev.tyler.wiki.ui.render.Images
import dev.tyler.wiki.ui.render.RenderPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where a tapped hatnote link leads: the chooser for an ambiguous title, else the article. */
sealed interface LinkTarget {
    data class Chooser(val title: String) : LinkTarget
    data class Article(val title: String) : LinkTarget
}

class ArticleViewModel(
    private val title: String,
    private val scale: ScalePreference,
    private val wheel: WheelPreference,
) : LoadableViewModel<ArticleDocument>() {

    /** Read from disk once per process, then moved only by the reader — no echo, no jump. */
    val scalePercent: StateFlow<Int> = scale.value

    init {
        load()
    }

    override suspend fun fetch(): ArticleDocument = WikiGraph.repository.article(title)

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
                WikiGraph.repository.isDisambiguation(target)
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

    private val _pages = MutableSharedFlow<Int>(extraBufferCapacity = 16)

    /** Page turns from the scroll wheel: +1 reads on, −1 goes back. */
    val pages: SharedFlow<Int> = _pages.asSharedFlow()

    /** The wheel turns pages while the setting is on; otherwise it goes to LightOS (brightness). */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val direction = WheelPaging.direction(keyCode) ?: return false
        if (!wheel.value.value) return false
        // Turns while the article loads are used up, not saved to land as page jumps later.
        if (mode.value is Mode.Loaded) _pages.tryEmit(direction)
        return true
    }

    /** The release of a turn this screen used is used too, so LightOS never sees half a detent. */
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        WheelPaging.direction(keyCode) != null && wheel.value.value
}

/** Full-screen overlays stacked over the article; at most one at a time. */
private sealed interface ArticleOverlay {
    data object Contents : ArticleOverlay
    data class Zoom(val start: Int) : ArticleOverlay
}

/** One finite article; the screen ends where the article ends. */
class ArticleScreen(
    sealedActivity: SealedLightActivity,
    private val title: String,
) : LightScreen<Unit, ArticleViewModel>(sealedActivity) {

    override val viewModelClass: Class<ArticleViewModel> get() = ArticleViewModel::class.java

    /** Recordings play only while this article is on screen, and only after a tap. */
    private val audio = ArticleAudio(DefaultLightAudio(sealedActivity))

    /** Held by the screen, not the composition: back from a linked page returns to the same place. */
    private val listState = LazyListState()

    override fun createViewModel(): ArticleViewModel {
        Images.initDiskCache(lightContext.filesDir) // before any image load — idempotent
        return ArticleViewModel(
            title,
            WikiGraph.scalePreference(lightContext.dataStore),
            WikiGraph.wheelPreference(lightContext.dataStore),
        )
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
        key(this) { Article() }
    }

    @Composable
    private fun Article() {
        val themeColors by LightThemeController.colors.collectAsState()
        val mode by viewModel.mode.collectAsState()
        val scale by viewModel.scalePercent.collectAsState()
        val audioState by audio.state.collectAsState()

        val scope = rememberCoroutineScope()
        var overlay by remember { mutableStateOf<ArticleOverlay?>(null) }
        val linkTarget by viewModel.linkTarget.collectAsState()
        val density = LocalDensity.current

        LaunchedEffect(linkTarget) {
            when (val target = linkTarget) {
                is LinkTarget.Chooser -> {
                    viewModel.linkConsumed()
                    navigateTo({ activity -> DisambiguationScreen(activity, target.title) })
                }
                is LinkTarget.Article -> {
                    viewModel.linkConsumed()
                    navigateTo({ activity -> ArticleScreen(activity, target.title) })
                }
                null -> Unit
            }
        }

        LaunchedEffect(Unit) {
            viewModel.pages.collect { direction ->
                if (overlay != null) return@collect // the wheel turns article pages, not overlay pages
                if (listState.layoutInfo.totalItemsCount == 0) return@collect // nothing laid out yet
                val linePx = with(density) {
                    (ArticleTypography.spFor(ArticleTypography.BODY_EM, scale) * ArticleTypography.BODY_LINE_HEIGHT).sp.toPx()
                }
                try {
                    listState.scrollBy(direction * WheelPaging.distance(listState.layoutInfo.viewportSize.height, linePx))
                } catch (e: CancellationException) {
                    // A finger dragging the article outranks a page turn and cancels it.
                    // Drop that turn and keep listening — unless this effect itself is ending.
                    currentCoroutineContext().ensureActive()
                }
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
                            contentDescription = "Back",
                        ),
                        // Tapping the title returns to the top of the article.
                        center = LightTopBarCenter.Text(title, onClick = { scope.launch { listState.scrollToItem(0) } }),
                        rightButton = if (headings.isNotEmpty()) {
                            LightBarButton.LightIcon(
                                icon = LightIcons.LIST,
                                onClick = { overlay = ArticleOverlay.Contents },
                                contentDescription = "Contents",
                            )
                        } else {
                            null
                        },
                        modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                    )
                    when (val m = mode) {
                        is LoadableViewModel.Mode.Loading -> StatusLine("Loading…")

                        is LoadableViewModel.Mode.Error ->
                            ErrorRetry(m.message) { viewModel.load() }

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
                                        contentDescription = "Smaller text",
                                        onClick = viewModel::decreaseScale,
                                    ),
                                    LightBarButton.Icon(
                                        painter = larger,
                                        contentDescription = "Larger text",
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightThemeTokens.colors.background),
    ) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(
                icon = LightIcons.BACK,
                onClick = onClose,
                contentDescription = "Close contents",
            ),
            center = LightTopBarCenter.Text("Contents"),
            modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // "(Top)", as Wikipedia's own contents begins: back to the lead.
            item(key = "top") {
                LightText(
                    text = "(Top)",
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
