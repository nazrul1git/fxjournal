package com.nazrul.fxjournal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val light = lightColorScheme(
    primary = Color(0xFF0F5C46), onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EFE4), onPrimaryContainer = Color(0xFF06382A),
    secondary = Color(0xFF475569), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5EFE4), onSecondaryContainer = Color(0xFF06382A),
    background = Color(0xFFF4F6F8), onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF4F6F8), onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8ECF1), onSurfaceVariant = Color(0xFF526072),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF94A3B8), outlineVariant = Color(0xFFDDE3EA),
)

private val dark = darkColorScheme(
    primary = Color(0xFF4FD1A5), onPrimary = Color(0xFF042F22),
    primaryContainer = Color(0xFF12483A), onPrimaryContainer = Color(0xFFCDF5E6),
    secondary = Color(0xFFA7B4C6), onSecondary = Color(0xFF14202F),
    secondaryContainer = Color(0xFF12483A), onSecondaryContainer = Color(0xFFCDF5E6),
    background = Color(0xFF0B1118), onBackground = Color(0xFFE6EDF5),
    surface = Color(0xFF0B1118), onSurface = Color(0xFFE6EDF5),
    surfaceVariant = Color(0xFF1C2633), onSurfaceVariant = Color(0xFF9FAEC0),
    surfaceContainerLowest = Color(0xFF0B1118), surfaceContainerLow = Color(0xFF131B25),
    surfaceContainer = Color(0xFF131B25), surfaceContainerHigh = Color(0xFF17202C),
    surfaceContainerHighest = Color(0xFF17202C),
    outline = Color(0xFF526072), outlineVariant = Color(0xFF26313F),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private fun TextStyle.strong(weight: FontWeight = FontWeight.SemiBold) = copy(fontWeight = weight, letterSpacing = 0.sp)

private val typography = Typography().let {
    it.copy(
        headlineMedium = it.headlineMedium.strong(FontWeight.Bold),
        titleLarge = it.titleLarge.strong(FontWeight.Bold),
        titleMedium = it.titleMedium.strong(),
        labelLarge = it.labelLarge.strong(),
    )
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dark else light,
        shapes = shapes,
        typography = typography,
        content = content,
    )
}

/** The one card style: flat, with a thin border. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}
