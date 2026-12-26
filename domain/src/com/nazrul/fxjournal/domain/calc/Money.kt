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
