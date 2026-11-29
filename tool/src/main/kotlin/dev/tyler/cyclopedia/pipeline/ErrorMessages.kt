package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.lang.Strings
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Maps exceptions surfacing through the repository → calm, user-facing copy.
 * Raw `UnknownHostException: Unable to resolve host …` strings would otherwise
 * leak into the UI (search + article error states).
 *
 * Order matters: more specific subclasses of [IOException] are checked before
 * the generic IOException branch.
 */
fun friendlyErrorMessage(e: Throwable, strings: Strings = Strings.EN): String = when (e) {
    is UnknownHostException -> strings.errorOffline
    is SocketTimeoutException -> strings.errorTimeout
    is IOException -> strings.errorNetwork
    else -> strings.errorUnknown
}
