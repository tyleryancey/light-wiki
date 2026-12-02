package dev.tyler.wiki.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ArticleViewModel(
    private val title: String,
    private val scale: ScalePreference,
) : LoadableViewModel<ArticleDocument>() {

    /** Read from disk once per process, then moved only by the reader — no echo, no jump. */
    val scalePercent: StateFlow<Int> = scale.value

    init {
        load()
    }

    override suspend fun fetch(): ArticleDocument = WikiGraph.repository.article(title)

    fun increaseScale() = scale.set(ArticleTypography.stepUp(scalePercent.value))

    fun decreaseScale() = scale.set(ArticleTypography.stepDown(scalePercent.value))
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

    override fun createViewModel(): ArticleViewModel {
        Images.initDiskCache(lightContext.filesDir) // before any image load — idempotent
        return ArticleViewModel(title, WikiGraph.scalePreference(lightContext.dataStore))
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

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val mode by viewModel.mode.collectAsState()
        val scale by viewModel.scalePercent.collectAsState()
        val audioState by audio.state.collectAsState()

        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        var overlay by remember { mutableStateOf<ArticleOverlay?>(null) }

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
                        center = LightTopBarCenter.Text(title),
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
