package com.solocrew.crewcast.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.net.LanAddress

private const val MAX_LENGTH = 21 // 255.255.255.255:65535

/** Its own keypad, because TV keyboards cover half the screen and hide the dot and the colon. */
@Composable
fun AddressScreen(initial: String, onConnect: (host: String, port: Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val firstKey = remember { FocusRequester() }
    FocusOnStart(firstKey)

    fun type(char: Char) {
        error = null
        if (text.length < MAX_LENGTH) text += char
    }

    fun delete() {
        error = null
        text = text.dropLast(1)
    }

    fun connect() {
        when (val result = LanAddress.parse(text)) {
            is LanAddress.Result.Valid -> onConnect(result.host, result.port)
            is LanAddress.Result.Invalid -> error = result.message
        }
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            // Number keys on a remote or a connected keyboard.
            val char = event.utf16CodePoint.toChar()
            val typed = char in '0'..'9' || char == '.' || char == ':'
            if (typed && event.type == KeyEventType.KeyDown) type(char)
            typed
        },
    ) {
        Brand(Modifier.padding(start = SideMargin, top = 30.dp))
        Row(
            Modifier.fillMaxSize().padding(horizontal = SideMargin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(72.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Enter the address", style = Type.Title, color = Palette.Text)
                Text(
                    "Use the numbers from the Same Wi‑Fi link in the Crewcast window, after http:// and up to the next slash.",
                    style = Type.Body,
                    color = Palette.Muted,
                )
                Box(
                    Modifier.padding(top = 8.dp).fillMaxWidth().height(56.dp)
                        .background(Palette.Card, RoundedCornerShape(10.dp)).padding(horizontal = 18.dp)
                        .semantics { contentDescription = "Address: $text" },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) {
                        Text("192.168.1.5:54321", style = Type.Heading, color = Palette.Outline)
                    } else {
                        Text(text, style = Type.Heading, color = Palette.Text)
                    }
                }
                Text(error.orEmpty(), style = Type.Label, color = Palette.Warning, modifier = Modifier.height(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in listOf("123", "456", "789", ".0:")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (char in row) {
                            Key(
                                onClick = { type(char) },
                                modifier = if (char == '1') Modifier.focusRequester(firstKey) else Modifier,
                            ) { Text(char.toString(), style = Type.Heading) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Key(onClick = ::delete) {
                        Icon(Icons.Backspace, contentDescription = "Delete", modifier = Modifier.size(24.dp))
                    }
                    Key(onClick = ::connect, width = 154.dp) { Text("Connect", style = Type.Section) }
                }
            }
        }
    }
}

@Composable
private fun Key(onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 72.dp, content: @Composable () -> Unit) {
    FocusCard(onClick = onClick, modifier = modifier.size(width, 52.dp), radius = 10.dp) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}
