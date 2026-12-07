package com.scr01.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object Palette {
    val Bg = Color(0xFFF3F3F6)
    val Card = Color(0xFFFFFFFF)
    val Ink = Color(0xFF17171A)
    val Sub = Color(0xFF86868B)
    val Faint = Color(0xFFB4B4B8)
    val Red = Color(0xFFFF5442)
    val Cyan = Color(0xFF34C2DE)
    val Purple = Color(0xFF6656E8)
    val Green = Color(0xFF2CC074)
    val Blue = Color(0xFF3480F6)
    val Grey = Color(0xFFE6E6EB)
    val SoftGreen = Color(0xFFE2F5EA)
    val DeepGreen = Color(0xFF188C60)
}

@Composable
fun ScrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Palette.Blue,
            background = Palette.Bg,
            surface = Palette.Card,
            onSurface = Palette.Ink
        ),
        content = content
    )
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = Palette.Card,
        contentColor = Palette.Ink,
        shadowElevation = 3.dp,
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), content = content)
    }
}
