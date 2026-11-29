package dev.tyler.wiki.ui

import com.thelightphone.lp3Keyboard.ui.LightDeviceKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WheelPagingTest {

    @Test
    fun `turning the wheel down reads on, up reads back`() {
        assertEquals(1, WheelPaging.direction(LightDeviceKeys.RotaryTurnDown.keyCode))
        assertEquals(-1, WheelPaging.direction(LightDeviceKeys.RotaryTurnUp.keyCode))
    }

    @Test
    fun `the press and every other key are left alone`() {
        assertNull(WheelPaging.direction(LightDeviceKeys.RotaryButtonPress.keyCode))
        assertNull(WheelPaging.direction(LightDeviceKeys.VolumeUp.keyCode))
    }

    @Test
    fun `a page is the screen less two lines, so the reader keeps their place`() {
        assertEquals(880f, WheelPaging.distance(viewportPx = 1000, linePx = 60f))
    }

    @Test
    fun `a page is never less than half the screen`() {
        assertEquals(100f, WheelPaging.distance(viewportPx = 200, linePx = 60f))
    }
}
