package dev.tyler.wiki.ui

import com.thelightphone.lp3Keyboard.ui.LightDeviceKeys

/** The LP3's scroll wheel as page turns through an article. */
object WheelPaging {

    /** +1 to read on (the wheel turned toward the bottom of the phone), −1 to go back; null for any other key. */
    fun direction(keyCode: Int): Int? = when (keyCode) {
        LightDeviceKeys.RotaryTurnDown.keyCode -> 1
        LightDeviceKeys.RotaryTurnUp.keyCode -> -1
        else -> null
    }

    /** One page: the visible height less two lines, so the last lines read stay in view; never under half a screen. */
    fun distance(viewportPx: Int, linePx: Float): Float =
        maxOf(viewportPx - 2f * linePx, viewportPx / 2f)
}
