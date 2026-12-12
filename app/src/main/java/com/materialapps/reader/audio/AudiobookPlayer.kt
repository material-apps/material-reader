package com.materialapps.reader.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Handler
import android.os.Looper

/**
 * Playback states for [AudiobookPlayer].
 */
enum class AudioPlayerState {
    IDLE,
    PREPARING,
    READY,
    PLAYING,
    PAUSED,
    COMPLETED,
    ERROR,
    RELEASED,
}

/**
 * Framework [MediaPlayer] controller for audiobook files (for example MP3,
 * AAC/M4A/M4B) played by a later player screen.
 *
 * Platform [MediaPlayer] support for containers and codecs (MP3, AAC, M4A,
 * Ogg, and similar) is device dependent, so a file that prepares on one
 * device may report [AudioPlayerState.ERROR] on another.
 *
 * This class intentionally contains no UI, service, permission, or
 * background-playback logic. Whether playback continues in the background,
 * and any foreground service that may be required, is a decision for a
 * later slice.
 *
 * All public methods must be called on the main thread, and
 * [onStateChanged] is invoked on the main thread for every state change as
 * well as every 500 ms ticker update while playing. Exceptions thrown by
 * the callback are swallowed so a faulty listener cannot break playback.
 *
 * Playback speed can be changed with [setSpeed]; it is coerced to
 * 0.5x-2.5x, applied immediately while ready/playing/paused, and otherwise
 * remembered and applied when the next file is prepared.
 */
class AudiobookPlayer(
    context: Context,
    private val onStateChanged: (AudioPlayerState, Int, Int) -> Unit = { _, _, _ -> Unit },
) {
    private val appContext: Context = context.applicationContext

    private val mainHandler = Handler(Looper.getMainLooper())

    private var isReleasedFlag: Boolean = false
    private var pendingAutoplay: Boolean = false
    private var speedField: Float = 1f

    private var player: MediaPlayer? = null
    private var lastPositionMs: Int = 0
    private var _durationMs: Int = 0

    /**
     * Current playback state. Readable externally; mutated only internally.
     */
    var state: AudioPlayerState = AudioPlayerState.IDLE
        private set

    /**
     * Duration of the prepared file in milliseconds, or 0 until prepared.
     */
    val durationMs: Int
        get() = _durationMs

    /**
     * Last known playback position in milliseconds. While playing or paused
     * this queries the player (guarded against `IllegalStateException`);
     * otherwise it returns the last position recorded by the ticker, a seek,
     * or completion.
     */
    val positionMs: Int
        get() {
            if (isReleasedFlag) return lastPositionMs
            return when (state) {
                AudioPlayerState.PLAYING, AudioPlayerState.PAUSED ->
                    runCatching { player?.currentPosition ?: lastPositionMs }
                        .getOrDefault(lastPositionMs)

                else -> lastPositionMs
            }
        }

    private val tickerRunnable: Runnable =
        object : Runnable {
            override fun run() {
                if (isReleasedFlag || state != AudioPlayerState.PLAYING) return
                lastPositionMs =
                    runCatching { player?.currentPosition ?: lastPositionMs }
                        .getOrDefault(lastPositionMs)
                        .coerceAtLeast(0)
                notifyCallback(
                    AudioPlayerState.PLAYING,
                    lastPositionMs,
                    _durationMs,
                )
                // The callback may have paused or released playback.
                if (!isReleasedFlag && state == AudioPlayerState.PLAYING) {
                    mainHandler.postDelayed(this, 500L)
                }
            }
        }

    /**
     * Loads [uri] asynchronously. When [autoplay] is true playback starts as
     * soon as the file is prepared; otherwise the player becomes ready.
     */
    fun load(uri: Uri, autoplay: Boolean = false) {
        loadInternal(autoplay) { mp -> mp.setDataSource(appContext, uri) }
    }

    /**
     * Loads the file at [path] asynchronously. When [autoplay] is true
     * playback starts as soon as the file is prepared; otherwise the player
     * becomes ready.
     */
    fun loadFile(path: String, autoplay: Boolean = false) {
        loadInternal(autoplay) { mp -> mp.setDataSource(path) }
    }

    /**
     * Starts or resumes playback from ready, paused, or completed.
     * From completed playback seeks back to 0 and starts over.
     * Calls in idle, preparing, playing, error, or released state are no-ops.
     */
    fun play() {
        if (isReleasedFlag) return
        runCatching { player?.setVolume(1f, 1f) }
        when (state) {
            AudioPlayerState.COMPLETED -> tryStart(seekToZero = true)
            AudioPlayerState.READY, AudioPlayerState.PAUSED ->
                tryStart(seekToZero = false)

            else -> Unit
        }
    }

    /**
     * Pauses playback if currently playing.
     */
    fun pause() {
        if (isReleasedFlag || state != AudioPlayerState.PLAYING) return
        val mp = player ?: return
        val ok =
            runCatching {
                runCatching {
                    lastPositionMs = mp.currentPosition
                    Unit
                }
                mp.pause()
                true
            }.getOrDefault(false)
        stopTicker()
        if (ok) {
            updateState(AudioPlayerState.PAUSED)
        } else {
            updateState(AudioPlayerState.ERROR)
        }
    }

    /**
     * Seeks to [positionMs], coerced to the range 0..duration. No-op when
     * no file has been prepared yet (duration is 0).
     */
    fun seekTo(positionMs: Int) {
        if (isReleasedFlag) return
        if (_durationMs <= 0) return
        val mp = player ?: return
        val target = positionMs.coerceIn(0, _durationMs)
        val ok =
            runCatching {
                mp.seekTo(target)
                lastPositionMs = target
                true
            }.getOrDefault(false)
        if (ok) {
            notifyCallback(state, target, _durationMs)
        } else {
            updateState(AudioPlayerState.ERROR)
        }
    }

    /**
     * Sets playback speed, coerced to 0.5x-2.5x (non-finite values fall back
     * to 1x). Applied via playback parameters when ready, playing, or
     * paused; otherwise remembered and applied on prepare.
     */
    fun setSpeed(speed: Float) {
        if (isReleasedFlag) return
        speedField =
            if (speed.isNaN() || speed.isInfinite()) {
                1f
            } else {
                speed.coerceIn(0.5f, 2.5f)
            }
        val mp = player ?: return
        if (
            state == AudioPlayerState.READY ||
            state == AudioPlayerState.PLAYING ||
            state == AudioPlayerState.PAUSED
        ) {
            runCatching {
                mp.playbackParams = PlaybackParams().setSpeed(speedField)
            }
        }
    }

    /**
     * Sets playback volume, coerced to 0f..1f. Used by the sleep-timer fade;
     * volume is reset to 1f on load/prepare and on [play] so a fade from a
     * previous session does not persist.
     */
    fun setVolume(volume: Float) {
        if (isReleasedFlag) return
        val v =
            if (volume.isNaN() || volume.isInfinite()) {
                1f
            } else {
                volume.coerceIn(0f, 1f)
            }
        runCatching { player?.setVolume(v, v) }
    }

    /**
     * Releases the underlying player and removes ticker callbacks.
     * Idempotent: subsequent calls are no-ops and emit no callback.
     */
    fun release() {
        if (isReleasedFlag) return
        isReleasedFlag = true
        stopTicker()
        pendingAutoplay = false
        runCatching { player?.release() }
        player = null
        state = AudioPlayerState.RELEASED
        runCatching {
            onStateChanged(
                AudioPlayerState.RELEASED,
                lastPositionMs,
                _durationMs,
            )
        }
    }

    private fun loadInternal(
        autoplay: Boolean,
        reprepare: (MediaPlayer) -> Unit,
    ) {
        if (isReleasedFlag || state == AudioPlayerState.RELEASED) return
        pendingAutoplay = autoplay
        _durationMs = 0
        lastPositionMs = 0
        stopTicker()
        val result =
            runCatching {
                val mp = ensurePlayer()
                mp.reset()
                runCatching { mp.setVolume(1f, 1f) }
                // reset() may drop listeners on some implementations, so
                // always re-attach them after a reset.
                attachListeners(mp)
                reprepare(mp)
                updateState(AudioPlayerState.PREPARING)
                // The PREPARING callback may have released the player.
                if (!isReleasedFlag) {
                    mp.prepareAsync()
                }
            }
        if (result.isFailure) {
            pendingAutoplay = false
            updateState(AudioPlayerState.ERROR)
        }
    }

    private fun tryStart(seekToZero: Boolean) {
        val mp = player ?: return
        val ok =
            runCatching {
                if (seekToZero) {
                    mp.seekTo(0)
                    lastPositionMs = 0
                }
                mp.start()
                true
            }.getOrDefault(false)
        if (ok) {
            updateState(AudioPlayerState.PLAYING)
            startTicker()
        } else {
            updateState(AudioPlayerState.ERROR)
        }
    }

    private fun ensurePlayer(): MediaPlayer {
        val existing = player
        if (existing != null) return existing
        val created = MediaPlayer()
        player = created
        attachListeners(created)
        return created
    }

    private fun attachListeners(mp: MediaPlayer) {
        mp.setOnPreparedListener { preparedPlayer ->
            if (!isReleasedFlag) {
                val autoplay = pendingAutoplay
                pendingAutoplay = false
                _durationMs =
                    runCatching { preparedPlayer.duration }
                        .getOrDefault(0)
                        .coerceAtLeast(0)
                lastPositionMs = 0
                runCatching { preparedPlayer.setVolume(1f, 1f) }
                if (speedField != 1f) {
                    runCatching {
                        preparedPlayer.playbackParams =
                            PlaybackParams().setSpeed(speedField)
                    }
                }
                if (autoplay) {
                    val started =
                        runCatching {
                            preparedPlayer.start()
                            true
                        }.getOrDefault(false)
                    if (started) {
                        updateState(AudioPlayerState.PLAYING)
                        startTicker()
                    } else {
                        updateState(AudioPlayerState.ERROR)
                    }
                } else {
                    updateState(AudioPlayerState.READY)
                }
            }
        }
        mp.setOnCompletionListener { completedPlayer ->
            if (!isReleasedFlag) {
                stopTicker()
                val completedPosition =
                    runCatching { completedPlayer.currentPosition }
                        .getOrDefault(lastPositionMs)
                lastPositionMs =
                    if (_durationMs > 0) {
                        _durationMs
                    } else {
                        completedPosition.coerceAtLeast(0)
                    }
                updateState(AudioPlayerState.COMPLETED)
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            if (!isReleasedFlag) {
                stopTicker()
                pendingAutoplay = false
                updateState(AudioPlayerState.ERROR)
            }
            true
        }
    }

    private fun startTicker() {
        mainHandler.removeCallbacks(tickerRunnable)
        mainHandler.post(tickerRunnable)
    }

    private fun stopTicker() {
        mainHandler.removeCallbacks(tickerRunnable)
    }

    private fun updateState(newState: AudioPlayerState) {
        if (isReleasedFlag && newState != AudioPlayerState.RELEASED) return
        state = newState
        notifyCallback(newState, positionMs, durationMs)
    }

    private fun notifyCallback(
        callbackState: AudioPlayerState,
        callbackPositionMs: Int,
        callbackDurationMs: Int,
    ) {
        runCatching {
            onStateChanged(callbackState, callbackPositionMs, callbackDurationMs)
        }
    }
}
