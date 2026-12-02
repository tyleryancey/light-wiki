package dev.tyler.cyclopedia.ui

/**
 * Pan envelope for the zoom overlay (round 1, item 7; hardened per the
 * round-1 review): translation is bounded by the edges of the
 * ContentScale.Fit-fitted content, so a letterboxed image can never be
 * dragged off-screen on its short axis. Pure JVM.
 */
object ZoomMath {

    /** Max |translationX| / |translationY| for a bitmap Fit-scaled into a container at [zoom]. */
    fun panBounds(bitmapW: Int, bitmapH: Int, containerW: Int, containerH: Int, zoom: Float): Pair<Float, Float> {
        if (bitmapW <= 0 || bitmapH <= 0 || containerW <= 0 || containerH <= 0) return 0f to 0f
        val fit = minOf(containerW.toFloat() / bitmapW, containerH.toFloat() / bitmapH)
        val maxX = ((bitmapW * fit * zoom - containerW) / 2f).coerceAtLeast(0f)
        val maxY = ((bitmapH * fit * zoom - containerH) / 2f).coerceAtLeast(0f)
        return maxX to maxY
    }
}
