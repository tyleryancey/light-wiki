package dev.tyler.cyclopedia.ui

import androidx.compose.runtime.staticCompositionLocalOf
import dev.tyler.cyclopedia.lang.Strings

/** The reading language's words, provided at each screen's root and read by everything it draws. */
val LocalStrings = staticCompositionLocalOf { Strings.EN }
