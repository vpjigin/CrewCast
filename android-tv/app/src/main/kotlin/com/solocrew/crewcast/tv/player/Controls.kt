package com.solocrew.crewcast.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.ui.FocusOnStart
import com.solocrew.crewcast.tv.ui.Icons
import com.solocrew.crewcast.tv.ui.Palette
import com.solocrew.crewcast.tv.ui.PillButton
import com.solocrew.crewcast.tv.ui.SideMargin
import com.solocrew.crewcast.tv.ui.Type
import com.solocrew.crewcast.tv.ui.formatTime

private val Scrim = Color(0xFF0A0C10)

@Composable
internal fun Controls(
    title: String,
    from: String,
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    startOnSeekBar: Boolean,
    returnTo: Panel?,
    hasAudioChoice: Boolean,
    hasSubtitles: Boolean,
    onTogglePlay: () -> Unit,
    onSkip: (Long) -> Unit,
    onPanel: (Panel) -> Unit,
) {
    val seekBar = remember { FocusRequester() }
    val playButton = remember { FocusRequester() }
    val audioButton = remember { FocusRequester() }
    val subtitleButton = remember { FocusRequester() }
    var lastPanel by remember { mutableStateOf<Panel?>(null) }

    FocusOnStart(if (startOnSeekBar) seekBar else playButton)
    LaunchedEffect(returnTo) {
        if (returnTo == null) {
            when (lastPanel) {
                Panel.Audio -> audioButton.requestFocus()
                Panel.Subtitles -> subtitleButton.requestFocus()
                null -> Unit
            }
        }
        lastPanel = returnTo
    }

    // While a track list is open the remote stays inside it.
    Box(Modifier.fillMaxSize().focusProperties { canFocus = returnTo == null }) {
        Box(
            Modifier.fillMaxWidth().height(170.dp)
                .background(Brush.verticalGradient(0.25f to Scrim.copy(alpha = 0.9f), 1f to Color.Transparent)),
        )
        Box(
            Modifier.fillMaxWidth().height(230.dp).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.7f to Scrim.copy(alpha = 0.95f))),
        )
        Column(Modifier.padding(horizontal = SideMargin, vertical = 30.dp).width(620.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = Type.Heading, color = Palette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Original file from $from", style = Type.Label, color = Color(0xFFDFE4EC), maxLines = 1)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = SideMargin).padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(formatTime(position), style = Type.Label, color = Palette.Text)
                SeekBar(position, duration, onSkip, onTogglePlay, Modifier.weight(1f).focusRequester(seekBar))
                Text(formatTime(duration), style = Type.Label, color = Palette.Text)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("10", { onSkip(-SKIP_MS) }, icon = Icons.Back10, label = "Back 10 seconds", container = Color.Transparent)
                PillButton(
                    text = null,
                    onClick = onTogglePlay,
                    icon = if (isPlaying) Icons.Pause else Icons.Play,
                    label = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.focusRequester(playButton),
                )
                PillButton("10", { onSkip(SKIP_MS) }, icon = Icons.Forward10, label = "Forward 10 seconds", container = Color.Transparent)
                Spacer(Modifier.weight(1f))
                if (hasAudioChoice) {
                    PillButton("Audio", { onPanel(Panel.Audio) }, Modifier.focusRequester(audioButton), Icons.Audio)
                }
                if (hasSubtitles) {
                    PillButton("Subtitles", { onPanel(Panel.Subtitles) }, Modifier.focusRequester(subtitleButton), Icons.Subtitles)
                }
            }
        }
    }
}

/** Left and right move by 10 seconds, and faster the longer the button is held. */
@Composable
private fun SeekBar(position: Long, duration: Long, onSkip: (Long) -> Unit, onTogglePlay: () -> Unit, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val played = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(
        modifier
            .height(28.dp)
            .semantics { contentDescription = "Position ${formatTime(position)} of ${formatTime(duration)}" }
            .onKeyEvent { event ->
                val step = when (event.nativeKeyEvent.repeatCount) {
                    in 0..5 -> SKIP_MS
                    in 6..20 -> 3 * SKIP_MS
                    else -> 6 * SKIP_MS
                }
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    Key.DirectionLeft -> { if (down) onSkip(-step); true }
                    Key.DirectionRight -> { if (down) onSkip(step); true }
                    Key.DirectionCenter, Key.Enter -> {
                        if (down && event.nativeKeyEvent.repeatCount == 0) onTogglePlay()
                        true
                    }
                    else -> false
                }
            }
            .focusable(interactionSource = interactions)
            .drawBehind {
                val thickness = (if (focused) 7.dp else 5.dp).toPx()
                val top = (size.height - thickness) / 2
                val radius = CornerRadius(thickness / 2)
                drawRoundRect(Color.White.copy(alpha = 0.28f), Offset(0f, top), Size(size.width, thickness), radius)
                drawRoundRect(Palette.Accent, Offset(0f, top), Size(size.width * played, thickness), radius)
                drawCircle(Color.White, (if (focused) 10.dp else 6.dp).toPx(), Offset(size.width * played, size.height / 2))
            },
    )
}

@Composable
internal fun TrackPanel(title: String, options: List<TrackOption>, onChoose: (TrackOption) -> Unit, modifier: Modifier = Modifier) {
    val start = options.indexOfFirst { it.selected }.coerceAtLeast(0)
    val focus = remember { FocusRequester() }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    FocusOnStart(focus)
    Column(
        modifier.fillMaxHeight().width(380.dp).background(Palette.Card).padding(horizontal = 28.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = Type.Heading, color = Palette.Text)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(options) { index, option ->
                Surface(
                    onClick = { if (option.supported) onChoose(option) },
                    modifier = Modifier.fillMaxWidth().then(if (index == start) Modifier.focusRequester(focus) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Palette.CardFocused,
                        contentColor = Palette.Text,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Palette.Background,
                        pressedContainerColor = Color.White,
                        pressedContentColor = Palette.Background,
                    ),
                ) {
                    Row(
                        Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(option.label, style = Type.Label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (!option.supported) Text("This TV can’t play it", style = Type.Label.copy(fontSize = Type.Label.fontSize * 0.86f))
                        }
                        if (option.selected) Icon(Icons.Check, contentDescription = "Selected", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
