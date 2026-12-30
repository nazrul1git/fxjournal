package com.nazrul.fxjournal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.compact
import com.nazrul.fxjournal.domain.model.Decimal

/** Highest and lowest value of a chart, always including zero. */
private fun range(values: List<Decimal>): Pair<Decimal, Decimal> =
    maxOf(values.maxOrNull() ?: Decimal.ZERO, Decimal.ZERO) to minOf(values.minOrNull() ?: Decimal.ZERO, Decimal.ZERO)

/** Gains rise above the zero line and losses hang below it. */
@Composable
fun BarChart(values: List<Decimal>) {
    val (top, bottom) = range(values)
    val gain = profitColor(Decimal(1))
    val loss = profitColor(Decimal(-1))
    val axis = MaterialTheme.colorScheme.outline
    Column(Modifier.fillMaxWidth()) {
        Text(top.compact(), style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val span = (top.raw - bottom.raw).toFloat().coerceAtLeast(1f)
            val zero = size.height * (top.raw / span)
            val slot = size.width / values.size.coerceAtLeast(10)
            values.forEachIndexed { index, value ->
                val height = size.height * (kotlin.math.abs(value.raw) / span)
                val y = if (value > Decimal.ZERO) zero - height else zero
                drawRect(if (value > Decimal.ZERO) gain else loss, Offset(index * slot + slot * 0.15f, y), Size(slot * 0.7f, height))
            }
            drawLine(axis, Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
        }
        Text(bottom.compact(), style = MaterialTheme.typography.labelSmall)
    }
}
