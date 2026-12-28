@file:OptIn(UnstableApi::class)

package com.solocrew.crewcast.tv.player

import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.ui.MessageScreen
import com.solocrew.crewcast.tv.ui.Palette
import com.solocrew.crewcast.tv.ui.Spinner
import com.solocrew.crewcast.tv.ui.Type
import kotlinx.coroutines.delay

internal const val SKIP_MS = 10_000L
private const val HIDE_AFTER_MS = 4_000L
private const val NOTICE_MS = 7_000L

private fun createPlayer(context: Context, url: String, headers: Map<String, String>): ExoPlayer {
    val http = DefaultHttpDataSource.Factory()
        .setUserAgent("CrewcastTV")
        .setDefaultRequestProperties(headers)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(15_000)
    return ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(http))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true,
        )
        .build()
        .apply { setMediaItem(MediaItem.fromUri(url)) }
}

@Composable
fun PlayerScreen(url: String, headers: Map<String, String>, title: String, from: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val player = remember { createPlayer(context, url, headers) }
    val state = remember { PlaybackState(player) }

    DisposableEffect(player) {
        player.addListener(state)
        player.prepare()
        player.play()
        onDispose {
            player.removeListener(state)
            player.release()
        }
    }
    // Give the TV's decoder back while another app is in front, and wait paused at the same place.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        player.pause()
        player.stop()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (player.playbackState == Player.STATE_IDLE && state.failure == null) player.prepare()
    }
    LaunchedEffect(state.ended) { if (state.ended) onExit() }

    val failure = state.failure
    if (failure != null) {
        MessageScreen(failure.title, failure.advice, onRetry = state::retry, onBack = onExit)
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = {
                    PlayerView(it).apply {
                        useController = false
                        isFocusable = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        this.player = player
                    }
                },
                update = { it.keepScreenOn = state.isPlaying },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
            PlayerOverlay(player, state, title, from, onExit)
        }
    }
}

internal enum class Panel { Audio, Subtitles }

/** Everything drawn on top of the video, and what the remote does. */
@Composable
internal fun PlayerOverlay(player: Player, state: PlaybackState, title: String, from: String, onExit: () -> Unit) {
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var onSeekBar by remember { mutableStateOf(false) }
    var interactions by remember { mutableIntStateOf(0) }
    var heldKey by remember { mutableStateOf<Key?>(null) }
    var position by remember { mutableLongStateOf(0L) }
    val screenFocus = remember { FocusRequester() }

    fun skip(ms: Long) {
        val end = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        player.seekTo((player.currentPosition + ms).coerceIn(0, end))
        position = player.currentPosition
    }

    fun togglePlay() {
        if (player.playWhenReady) player.pause() else player.play()
    }

    fun show(seekBar: Boolean) {
        onSeekBar = seekBar
        controls = true
    }

    BackHandler {
        when {
            panel != null -> panel = null
            controls && state.isPlaying -> controls = false
            else -> onExit()
        }
    }

    LaunchedEffect(controls, state.isPlaying, panel, interactions) {
        if (controls && state.isPlaying && panel == null) {
            delay(HIDE_AFTER_MS)
            controls = false
        }
    }
    LaunchedEffect(controls) { if (!controls) screenFocus.requestFocus() }
    LaunchedEffect(controls) {
        while (controls) {
            position = player.currentPosition
            delay(250)
        }
    }
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(NOTICE_MS)
            state.notice = null
        }
    }

    /** Media buttons always work. The arrows and OK are only handled here while the controls are hidden. */
    fun onKey(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyUp) {
            // The press was used here, so its release mustn't click a button that has just appeared.
            return (heldKey == event.key).also { if (it) heldKey = null }
        }
        if (event.type != KeyEventType.KeyDown) return false
        interactions++
        when (event.key) {
            Key.MediaPlayPause -> { togglePlay(); show(seekBar = false) }
            Key.MediaPlay -> player.play()
            Key.MediaPause -> { player.pause(); show(seekBar = false) }
            Key.MediaFastForward, Key.MediaSkipForward -> { skip(SKIP_MS); show(seekBar = true) }
            Key.MediaRewind, Key.MediaSkipBackward -> { skip(-SKIP_MS); show(seekBar = true) }
            Key.MediaStop -> onExit()
            else -> {
                if (controls) return false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); show(seekBar = false) }
                    Key.DirectionLeft -> { skip(-SKIP_MS); show(seekBar = true) }
                    Key.DirectionRight -> { skip(SKIP_MS); show(seekBar = true) }
                    Key.DirectionUp, Key.DirectionDown -> show(seekBar = false)
                    else -> return false
                }
            }
        }
        heldKey = event.key
        return true
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent(::onKey).focusRequester(screenFocus).focusable()) {
        if (state.isBuffering) Spinner(Modifier.align(Alignment.Center))
        state.notice?.let {
            Text(
                it,
                style = Type.Label,
                color = Palette.Warning,
                modifier = Modifier.align(Alignment.TopEnd).padding(30.dp)
                    .background(Palette.Background.copy(alpha = 0.92f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
        if (controls) {
            Controls(
                title = title,
                from = from,
                position = position,
                duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
                isPlaying = state.isPlaying,
                startOnSeekBar = onSeekBar,
                returnTo = panel,
                hasAudioChoice = state.audio.size > 1,
                hasSubtitles = state.subtitles.isNotEmpty(),
                onTogglePlay = ::togglePlay,
                onSkip = ::skip,
                onPanel = { panel = it },
            )
        }
        panel?.let { open ->
            TrackPanel(
                title = if (open == Panel.Audio) "Audio" else "Subtitles",
                options = if (open == Panel.Audio) state.audio else state.subtitles,
                onChoose = {
                    if (open == Panel.Audio) state.chooseAudio(it) else state.chooseSubtitle(it)
                    panel = null
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}
