package dev.tyler.cyclopedia.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import dev.tyler.cyclopedia.model.Block
import dev.tyler.cyclopedia.model.FigureKind
import dev.tyler.cyclopedia.ui.render.Images

private val GRAYSCALE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/**
 * The article's pictures full screen, in reading order: swipe sideways for
 * the next one, pinch to zoom, drag to pan, double-tap to toggle. Bitmaps
 * come from the in-memory and disk caches the article already filled; the
 * set is the article's own figures, so the swipe ends where they end.
 */
@Composable
internal fun ZoomOverlay(figures: List<Block.Figure>, start: Int, onClose: () -> Unit) {
    if (figures.isEmpty()) return
    val pager = rememberPagerState(initialPage = start.coerceIn(0, figures.lastIndex)) { figures.size }
    var zoomedPage by remember { mutableStateOf(-1) }
    val current = figures[pager.currentPage]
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
                contentDescription = strings.closeImage,
            ),
            center = if (figures.size > 1) LightTopBarCenter.Text(strings.fill(strings.pageOf, "${pager.currentPage + 1}", "${figures.size}")) else null,
            modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
        )
        HorizontalPager(
            state = pager,
            userScrollEnabled = zoomedPage != pager.currentPage,
            key = { it },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            ZoomPage(
                figure = figures[page],
                onZoomed = { zoomed ->
                    if (zoomed) zoomedPage = page else if (zoomedPage == page) zoomedPage = -1
                },
            )
        }
        val note = when (current.kind) {
            FigureKind.MAP -> strings.mapCredit
            FigureKind.VIDEO_STILL -> strings.videoNotShown
            FigureKind.IMAGE -> null
        }
        listOfNotNull(current.caption, note).forEach { line ->
            LightText(
                text = line,
                variant = LightTextVariant.Detail,
                lighten = true,
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 1f.gridUnitsAsDp())
                    .padding(bottom = 0.4f.gridUnitsAsDp()),
            )
        }
    }
}

private sealed interface PageLoad {
    data object Loading : PageLoad
    data class Ready(val bitmap: ImageBitmap) : PageLoad
    data object Failed : PageLoad
}

/**
 * One zoomable picture. A one-finger drag at fit size is left to the pager
 * (that is the swipe); two fingers, or any drag once zoomed in, belong to
 * the picture.
 */
@Composable
private fun ZoomPage(figure: Block.Figure, onZoomed: (Boolean) -> Unit) {
    val load = produceState<PageLoad>(PageLoad.Loading, figure.src) {
        value = Images.load(figure.src)?.let { PageLoad.Ready(it) } ?: PageLoad.Failed
    }.value
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var container by remember { mutableStateOf(IntSize.Zero) }
    val strings = LocalStrings.current

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { container = it },
    ) {
        when (load) {
            is PageLoad.Loading -> Text(text = strings.loading, style = LightThemeTokens.typography.detail.copy(color = LightThemeTokens.colors.contentSecondary))
            is PageLoad.Failed -> Text(text = strings.pictureFailed, style = LightThemeTokens.typography.detail.copy(color = LightThemeTokens.colors.contentSecondary))
            is PageLoad.Ready -> {
                val bitmap = load.bitmap
                fun clamp(candidate: Offset, scale: Float): Offset {
                    // Bounded by the Fit-scaled CONTENT edges, not the container — else a
                    // letterboxed image drags off-screen on its short axis (review C6).
                    val (maxX, maxY) = ZoomMath.panBounds(bitmap.width, bitmap.height, container.width, container.height, scale)
                    return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
                }
                fun setZoom(value: Float) {
                    zoom = value.coerceIn(1f, 6f)
                    offset = if (zoom > 1f) clamp(offset, zoom) else Offset.Zero
                    onZoomed(zoom > 1f)
                }
                Image(
                    bitmap = bitmap,
                    contentDescription = figure.caption ?: figure.alt ?: strings.image,
                    contentScale = ContentScale.Fit,
                    colorFilter = GRAYSCALE,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bitmap) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val fingers = event.changes.count { it.pressed }
                                    if (fingers >= 2 || zoom > 1f) {
                                        setZoom(zoom * event.calculateZoom())
                                        if (zoom > 1f) offset = clamp(offset + event.calculatePan(), zoom)
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .pointerInput(bitmap) {
                            detectTapGestures(onDoubleTap = { setZoom(if (zoom > 1f) 1f else 2.5f) })
                        }
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            }
        }
    }
}
