package com.solocrew.crewcast.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.net.Computer

private const val ENTER_ADDRESS = "enter-address"

@Composable
fun FindScreen(
    computers: List<Computer>,
    network: String?,
    isPaired: (Computer) -> Boolean,
    onOpen: (Computer) -> Unit,
    onEnterAddress: () -> Unit,
) {
    var focused by remember { mutableStateOf<String?>(null) }
    var remoteUsed by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val firstFocus = remember { FocusRequester() }
    val target = computers.firstOrNull()?.id ?: ENTER_ADDRESS

    // Move to the first computer when it appears, but never take the remote's position away from someone.
    LaunchedEffect(target, computers.none { it.id == focused }) {
        val lost = focused != ENTER_ADDRESS && computers.none { it.id == focused }
        if (lost || !remoteUsed) {
            list.scrollToItem(0)
            withFrameNanos { }
            firstFocus.requestFocus()
        }
    }

    Column(
        Modifier.fillMaxSize().padding(vertical = 30.dp).onPreviewKeyEvent { remoteUsed = true; false },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = SideMargin),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Brand()
            if (network != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Network, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(17.dp))
                    Text(network, style = Type.Label, color = Palette.Muted)
                }
            }
        }

        Column {
            Column(Modifier.padding(horizontal = SideMargin), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (computers.isEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Looking for your computer", style = Type.Title, color = Palette.Text)
                        Spinner(Modifier.size(26.dp))
                    }
                    Text("Open Crewcast on it and click Start sharing. It will show up here.", style = Type.Body, color = Palette.Muted)
                } else {
                    Text("Choose a computer", style = Type.Title, color = Palette.Text)
                    Text("Sharing videos on your network right now.", style = Type.Body, color = Palette.Muted)
                }
            }
            Spacer(Modifier.height(20.dp))
            LazyRow(
                state = list,
                contentPadding = PaddingValues(horizontal = SideMargin, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(computers, key = { it.id }) { computer ->
                    BigCard(
                        icon = Icons.Computer,
                        title = computer.name,
                        detail = (if (computer.videoCount == 1) "Sharing 1 video" else "Sharing ${computer.videoCount} videos") +
                            if (isPaired(computer)) " · Paired" else "",
                        live = true,
                        onClick = { onOpen(computer) },
                        modifier = (if (computer.id == target) Modifier.focusRequester(firstFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) focused = computer.id },
                    )
                }
                item(key = ENTER_ADDRESS) {
                    BigCard(
                        icon = Icons.Plus,
                        title = "Enter address",
                        detail = "If your computer isn’t shown",
                        live = false,
                        onClick = onEnterAddress,
                        modifier = (if (target == ENTER_ADDRESS) Modifier.focusRequester(firstFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) focused = ENTER_ADDRESS },
                    )
                }
            }
        }

        Text(
            "Don’t see it? The computer and this TV need to be on the same network. Guest Wi‑Fi usually keeps them apart.",
            style = Type.Label,
            color = Palette.Muted,
            modifier = Modifier.padding(horizontal = SideMargin),
        )
    }
}

@Composable
private fun BigCard(
    icon: ImageVector,
    title: String,
    detail: String,
    live: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusCard(
        onClick = onClick,
        modifier = modifier.size(width = 276.dp, height = 162.dp),
        container = if (live) Palette.Card else Color.Transparent,
        border = if (live) null else BorderStroke(1.5.dp, Palette.Outline),
    ) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, contentDescription = null, tint = if (live) Palette.AccentSoft else Palette.Muted, modifier = Modifier.size(40.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (live) Box(Modifier.size(7.dp).background(Palette.Green, CircleShape))
                    Text(detail, style = Type.Label, color = Palette.Muted, maxLines = 1)
                }
            }
        }
    }
}
