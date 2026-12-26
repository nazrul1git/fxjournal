package com.nazrul.fxjournal.domain.model

import kotlin.jvm.JvmInline
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Exact fixed-point number with 8 decimal places, stored as a Long.
 * Used for money, prices and lot sizes. Floating point is never used for storage.
 * Range: about +/- 92 billion.
 */
@Serializable(with = DecimalSerializer::class)
@JvmInline
value class Decimal(val raw: Long) : Comparable<Decimal> {
    operator fun plus(other: Decimal) = Decimal(raw + other.raw)
    operator fun minus(other: Decimal) = Decimal(raw - other.raw)
    operator fun unaryMinus() = Decimal(-raw)
    override fun compareTo(other: Decimal) = raw.compareTo(other.raw)

    override fun toString(): String {
        val sign = if (raw < 0) "-" else ""
        val whole = kotlin.math.abs(raw / SCALE)
        val fraction = kotlin.math.abs(raw % SCALE).toString().padStart(DIGITS, '0').trimEnd('0')
        return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
    }

    companion object {
        private const val DIGITS = 8
        private const val SCALE = 100_000_000L
        private val PATTERN = Regex("""([+-]?)(\d{1,10})(?:\.(\d{0,8}))?""")
        val ZERO = Decimal(0)

        /** Returns null for anything that is not a plain number in range. */
        fun parse(text: String): Decimal? {
            val match = PATTERN.matchEntire(text.trim()) ?: return null
            val (sign, whole, fraction) = match.destructured
            val units = whole.toLong()
            if (units >= Long.MAX_VALUE / SCALE) return null
            val raw = units * SCALE + fraction.padEnd(DIGITS, '0').toLong()
            return Decimal(if (sign == "-") -raw else raw)
        }
    }
}

/** Written as text, because JavaScript numbers cannot hold large Long values exactly. */
object DecimalSerializer : KSerializer<Decimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Decimal", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Decimal) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Decimal {
        val text = decoder.decodeString()
        return Decimal.parse(text) ?: throw SerializationException("Bad number: $text")
    }
}
