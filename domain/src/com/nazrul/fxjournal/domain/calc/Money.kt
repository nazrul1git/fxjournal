package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.AccountType
import com.nazrul.fxjournal.domain.model.Decimal

fun Iterable<Decimal>.total(): Decimal = fold(Decimal.ZERO) { sum, value -> sum + value }

/** Integer division, rounding half away from zero. */
internal fun divideRounded(value: Long, divisor: Long): Long {
    require(divisor > 0)
    val quotient = value / divisor
    val remainder = value % divisor
    return if (kotlin.math.abs(remainder) * 2 >= divisor) quotient + if (value < 0) -1 else 1 else quotient
}

/** Cent accounts are entered in cents, including starting balance and cash flows. */
fun Decimal.toUsd(type: AccountType): Decimal =
    if (type == AccountType.CENT) Decimal(divideRounded(raw, 100)) else this

/** For percentages and ratios only, never for money. */
internal fun ratio(numerator: Decimal, denominator: Decimal): Double? =
    if (denominator.raw == 0L) null else numerator.raw.toDouble() / denominator.raw.toDouble()

internal fun List<Decimal>.averageOrNull(): Decimal? =
    if (isEmpty()) null else Decimal(divideRounded(total().raw, size.toLong()))

/** Two decimal places with thousands separators, e.g. -1,234.50. */
fun Decimal.format2(): String {
    val hundredths = divideRounded(raw, 1_000_000)
    val absolute = kotlin.math.abs(hundredths)
    val whole = (absolute / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    val sign = if (hundredths < 0) "-" else ""
    return "$sign$whole.${(absolute % 100).toString().padStart(2, '0')}"
}

/** Short whole-dollar form for small spaces, e.g. +85, -1.2k, +3.4M. */
fun Decimal.compact(): String {
    val cents = divideRounded(raw, 1_000_000)
    val sign = if (cents > 0) "+" else if (cents < 0) "-" else ""
    val absolute = kotlin.math.abs(cents)
    fun oneDecimal(unit: Long, suffix: String): String {
        val tenths = divideRounded(absolute, unit / 10)
        return "$sign${tenths / 10}.${tenths % 10}$suffix"
    }
    return when {
        absolute >= 100_000_000 -> oneDecimal(100_000_000, "M")
        absolute >= 100_000 -> oneDecimal(100_000, "k")
        absolute >= 100 || absolute == 0L -> "$sign${divideRounded(absolute, 100)}"
        else -> "$sign${absolute / 100}.${(absolute % 100).toString().padStart(2, '0')}"
    }
}
