package com.solocrew.crewcast.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.net.CrewcastException
import com.solocrew.crewcast.tv.net.Problem
import com.solocrew.crewcast.tv.pairing.Pairing

private data class Ending(val title: String, val advice: String)

private fun Problem.toEnding() = Ending(title, advice)

/** Shows the code to compare with the computer, until its owner answers. */
@Composable
fun PairScreen(
    computerName: String,
    ask: suspend (onCode: (String) -> Unit) -> Pairing.Result,
    onPaired: () -> Unit,
    onBack: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var code by remember(attempt) { mutableStateOf<String?>(null) }
    var ending by remember(attempt) { mutableStateOf<Ending?>(null) }

    LaunchedEffect(attempt) {
        ending = try {
            when (ask { code = it }) {
                Pairing.Result.ALLOWED -> {
                    onPaired()
                    null
                }
                Pairing.Result.DENIED -> Ending("Not allowed", "Someone chose Don’t allow on $computerName.")
                Pairing.Result.EXPIRED -> Ending("Nobody answered", "Go to $computerName, then try again and click Allow there.")
                Pairing.Result.BUSY -> Problem.BUSY.toEnding()
                Pairing.Result.NOT_SUPPORTED -> Problem.UPDATE_NEEDED.toEnding()
            }
        } catch (e: CrewcastException) {
            e.problem.toEnding()
        }
    }

    val shownEnding = ending
    val shownCode = code
    when {
        shownEnding != null -> MessageScreen(shownEnding.title, shownEnding.advice, onRetry = { attempt++ }, onBack = onBack)
        shownCode == null -> LoadingScreen()
        else -> Code(computerName, shownCode, onBack)
    }
}

@Composable
private fun Code(computerName: String, code: String, onBack: () -> Unit) {
    val cancel = remember { FocusRequester() }
    FocusOnStart(cancel)
    Box(Modifier.fillMaxSize()) {
        Brand(Modifier.padding(start = SideMargin, top = 30.dp))
        Row(
            Modifier.fillMaxSize().padding(horizontal = SideMargin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(56.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Pair with $computerName", style = Type.Title, color = Palette.Text, maxLines = 3)
                Text(
                    "Look at the computer. Crewcast is asking to let this TV in. If it shows the same code, click Allow.",
                    style = Type.Body,
                    color = Palette.Muted,
                )
                Text("You only do this once for each computer.", style = Type.Label, color = Palette.Muted)
                PillButton("Cancel", onBack, Modifier.padding(top = 10.dp).focusRequester(cancel))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(
                    Modifier.clearAndSetSemantics { contentDescription = "Code ${code.toList().joinToString(" ")}" },
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (digit in code) {
                        Box(
                            Modifier.size(80.dp, 108.dp).background(Palette.CardFocused, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(digit.toString(), style = Type.Title.copy(fontSize = 64.sp, lineHeight = 72.sp), color = Color.White)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Palette.Accent, CircleShape))
                    Text("Waiting for you to click Allow", style = Type.Label, color = Palette.AccentSoft)
                }
            }
        }
    }
}
