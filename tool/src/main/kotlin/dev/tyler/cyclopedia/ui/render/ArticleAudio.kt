package dev.tyler.cyclopedia.ui.render

import com.thelightphone.sdk.audio.LightAudio
import com.thelightphone.sdk.audio.LightAudioItem
import com.thelightphone.sdk.audio.LightAudioPlayer
import com.thelightphone.sdk.audio.LightAudioSource
import com.thelightphone.sdk.audio.LightAudioUsage
import com.thelightphone.sdk.audio.LightMediaMetadata
import com.thelightphone.sdk.audio.LightPlayerSpec
import dev.tyler.cyclopedia.data.WikiHosts
import dev.tyler.cyclopedia.model.Block
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tap-to-play for an article's Commons recordings, through the SDK's own
 * player. Attached playback: it plays only while the article is on screen —
 * the screen pauses it when hidden and releases it when destroyed. One clip
 * at a time; nothing plays without a tap.
 *
 * The player streams with its own HTTP stack, not ours, so the host
 * allowlist is asserted here before any URL reaches it.
 */
class ArticleAudio(private val audio: LightAudio) {

    /** What the screen shows: which clip is current, and whether it is playing or failed. */
    data class State(val src: String? = null, val playing: Boolean = false, val failed: Set<String> = emptySet())

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var player: LightAudioPlayer? = null
    private var scope: CoroutineScope? = null

    fun toggle(clip: Block.Audio) {
        try {
            WikiHosts.assertAllowed(clip.src)
        } catch (_: IllegalArgumentException) {
            markFailed(clip.src)
            return
        }
        val current = _state.value
        val p = player ?: try {
            open()
        } catch (e: Exception) {
            android.util.Log.w(TAG, "player unavailable", e)
            markFailed(clip.src)
            return
        }
        if (current.src == clip.src) {
            if (current.playing) p.pause() else p.play()
            return
        }
        p.setMediaQueue(
            listOf(
                LightAudioItem(
                    source = LightAudioSource.UrlSource(clip.src),
                    metadata = LightMediaMetadata(
                        title = clip.title,
                        durationMs = clip.durationSeconds?.let { it * 1000L },
                    ),
                ),
            ),
        )
        _state.value = current.copy(src = clip.src, playing = false, failed = current.failed - clip.src)
        p.play()
    }

    fun pause() {
        player?.pause()
    }

    fun release() {
        scope?.cancel()
        scope = null
        player?.release()
        player = null
        _state.value = State(failed = _state.value.failed)
    }

    private fun open(): LightAudioPlayer {
        val p = audio.newPlayer(LightPlayerSpec(usage = LightAudioUsage.Music))
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        s.launch { p.isPlaying.collect { playing -> _state.value = _state.value.copy(playing = playing) } }
        s.launch {
            p.error.collect { error ->
                if (error != null) {
                    android.util.Log.w(TAG, "playback failed: ${error.diagnostic}")
                    _state.value.src?.let(::markFailed)
                }
            }
        }
        player = p
        scope = s
        return p
    }

    private fun markFailed(src: String) {
        val current = _state.value
        _state.value = current.copy(
            playing = if (current.src == src) false else current.playing,
            failed = current.failed + src,
        )
    }

    private companion object {
        const val TAG = "CyclopediaAudio"
    }
}
