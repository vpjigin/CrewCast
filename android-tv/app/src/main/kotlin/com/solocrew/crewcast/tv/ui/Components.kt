@file:OptIn(ExperimentalFoundationApi::class)

package com.solocrew.crewcast.tv.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.solocrew.crewcast.tv.R

@Composable
fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Image(painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(30.dp))
        Text("Crewcast", style = Type.Section.copy(fontSize = Type.Heading.fontSize * 0.86f), color = Palette.Text)
    }
}

/** Moves the remote here once the screen has been drawn; any earlier and the button wouldn't light up. */
@Composable
fun FocusOnStart(requester: FocusRequester) {
    LaunchedEffect(requester) {
        withFrameNanos { }
        requester.requestFocus()
    }
}

/** Scrolls just enough to keep the focused card this far from the edges, so titles around it stay visible. */
@Composable
fun KeepVisible(before: Dp, after: Dp, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val spec = remember(before, after, density) {
        val beforePx = with(density) { before.toPx() }
        val afterPx = with(density) { after.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val start = offset - beforePx
                val end = offset + size + afterPx - containerSize
                return when {
                    start < 0 -> start
                    end > 0 -> minOf(end, start)
                    else -> 0f
                }
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}

/** A card that gets a white outline while the remote is on it. */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    radius: Dp = 12.dp,
    container: Color = Palette.Card,
    border: BorderStroke? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            contentColor = Palette.Text,
            focusedContainerColor = Palette.CardFocused,
            focusedContentColor = Color.White,
            pressedContainerColor = Palette.CardFocused,
            pressedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = border?.let { Border(it, shape = shape) } ?: Border.None,
            focusedBorder = Border(BorderStroke(3.dp, Color.White), inset = 4.dp, shape = RoundedCornerShape(radius + 4.dp)),
        ),
        content = content,
    )
}

/** A button that turns white while the remote is on it. */
@Composable
fun PillButton(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    label: String? = null,
    container: Color = Palette.CardFocused,
) {
    Surface(
        onClick = onClick,
        modifier = if (label != null) modifier.semantics { contentDescription = label } else modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(if (text == null) 50.dp else 8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            contentColor = Palette.Text,
            focusedContainerColor = Color.White,
            focusedContentColor = Palette.Background,
            pressedContainerColor = Color.White,
            pressedContentColor = Palette.Background,
        ),
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).widthIn(min = 40.dp).padding(horizontal = if (text == null) 10.dp else 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            if (text != null) Text(text, style = Type.Section.copy(fontSize = Type.Label.fontSize))
        }
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    val angle by rememberInfiniteTransition(label = "spinner").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)),
        label = "angle",
    )
    Canvas(modifier.size(36.dp).semantics { contentDescription = "Loading" }) {
        val width = 4.dp.toPx()
        drawArc(Palette.Accent, angle, 270f, useCenter = false, style = Stroke(width, cap = StrokeCap.Round))
    }
}

/** A full-screen problem with something to do about it. */
@Composable
fun MessageScreen(title: String, advice: String, onRetry: (() -> Unit)?, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    FocusOnStart(focus)
    Column(
        Modifier.fillMaxSize().padding(horizontal = SideMargin),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = Type.Title, color = Palette.Text, modifier = Modifier.widthIn(max = 680.dp))
        Text(advice, style = Type.Body, color = Palette.Muted, modifier = Modifier.padding(top = 12.dp).widthIn(max = 600.dp))
        Row(Modifier.padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onRetry != null) {
                PillButton("Try again", onRetry, Modifier.focusRequester(focus))
                PillButton("Back", onBack)
            } else {
                PillButton("Back", onBack, Modifier.focusRequester(focus))
            }
        }
    }
}

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
}
