package com.solocrew.crewcast.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

object Palette {
    val Background = Color(0xFF14171C)
    val Card = Color(0xFF1B1F26)
    val CardFocused = Color(0xFF2B3240)
    val Outline = Color(0xFF414959)
    val Text = Color(0xFFE8EBF0)
    val Muted = Color(0xFFA9B2C0)
    val Accent = Color(0xFF5B8CFF)
    val AccentSoft = Color(0xFF9DB4FF)
    val Green = Color(0xFF34D399)
    val Warning = Color(0xFFFFCF70)
}

object Type {
    val Title = TextStyle(fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
    val Heading = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
    val Section = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    val Body = TextStyle(fontSize = 16.sp, lineHeight = 23.sp)
    val Label = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
}

/** Keeps content away from the screen edges, which some TVs cut off. */
val SideMargin = 48.dp

@Composable
fun CrewcastTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            background = Palette.Background,
            surface = Palette.Card,
            onBackground = Palette.Text,
            onSurface = Palette.Text,
        ),
        content = content,
    )
}
