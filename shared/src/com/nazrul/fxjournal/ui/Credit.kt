package com.nazrul.fxjournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

/** The flag is drawn, because emoji flags do not show in the built-in font. */
@Composable
fun Credit() {
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.credit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Official proportions 10:6, with the disc slightly toward the hoist.
        Canvas(Modifier.size(width = 20.dp, height = 12.dp)) {
            drawRect(Color(0xFF006A4E))
            drawCircle(Color(0xFFF42A41), radius = size.width / 5, center = Offset(size.width * 0.45f, size.height / 2))
        }
    }
}
