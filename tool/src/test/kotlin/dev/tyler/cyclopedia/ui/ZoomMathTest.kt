package dev.tyler.cyclopedia.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * R1-review C6: the zoom overlay's pan clamp must bound translation by the
 * ContentScale.Fit-fitted CONTENT edges, not the container — clamping by the
 * container lets a letterboxed image drag entirely off-screen on its short
 * axis. Pure math; ZoomOverlay feeds it real sizes.
 */
class ZoomMathTest {

    @Test
    fun `no pan at fit scale`() {
        assertEquals(0f to 0f, ZoomMath.panBounds(2000, 1000, 1000, 1000, zoom = 1f))
    }

    @Test
    fun `letterboxed axis stays pinned until the content outgrows it`() {
        // 2:1 bitmap in a square container: fit content is 1000x500.
        // Zoom 1.5 → 1500x750: x can pan 250, y (letterboxed) not at all.
        assertEquals(250f to 0f, ZoomMath.panBounds(2000, 1000, 1000, 1000, zoom = 1.5f))
        // Zoom 2 → 2000x1000: x 500, y exactly fills — still 0.
        assertEquals(500f to 0f, ZoomMath.panBounds(2000, 1000, 1000, 1000, zoom = 2f))
        // Zoom 4 → 4000x2000: both axes pan, y bounded by CONTENT (500),
        // which is smaller than a container-based bound (1500) would allow.
        assertEquals(1500f to 500f, ZoomMath.panBounds(2000, 1000, 1000, 1000, zoom = 4f))
    }

    @Test
    fun `degenerate sizes pan nowhere`() {
        assertEquals(0f to 0f, ZoomMath.panBounds(0, 0, 1000, 1000, zoom = 3f))
        assertEquals(0f to 0f, ZoomMath.panBounds(100, 100, 0, 0, zoom = 3f))
    }
}
