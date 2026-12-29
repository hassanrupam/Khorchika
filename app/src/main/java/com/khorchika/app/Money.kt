package com.khorchika.app

import java.math.BigDecimal

enum class Currency(val symbol: String, val label: String, val lakhGrouping: Boolean = false) {
    BDT("৳", "Bangladeshi taka", lakhGrouping = true),
    INR("₹", "Indian rupee", lakhGrouping = true),
    USD("$", "US dollar"),
    EUR("€", "Euro"),
    GBP("£", "British pound"),
}

private val maxAmount = BigDecimal("999999999.99")

/**
 * Parses typed text into minor units, or null if it is not a valid positive amount.
 * Accepts grouping commas and any Unicode digits, so Bangla keyboards (০-৯) work.
 */
fun parseAmount(text: String): Long? {
    val ascii = buildString {
        text.trim().forEach { c ->
            when {
                c.isDigit() -> append(Character.digit(c, 10))
                c == '.' -> append(c)
                c == ',' -> Unit
                else -> return null
            }
        }
    }
    val value = ascii.toBigDecimalOrNull() ?: return null
    if (value.signum() <= 0 || value > maxAmount || value.scale() > 2) return null
    return value.movePointRight(2).longValueExact()
}

/** Like [parseAmount], but zero is allowed, as an account can be empty. */
fun parseBalance(text: String): Long? =
    if (text.any { it.isDigit() } && text.all { it == '.' || it == ',' || (it.isDigit() && Character.digit(it, 10) == 0) }) 0
    else parseAmount(text)

/** Minor units as plain editable text: 125050 -> "1250.50", 125000 -> "1250". */
fun amountToInput(minor: Long): String {
    val fraction = minor % 100
    return if (fraction == 0L) "${minor / 100}" else "${minor / 100}.${fraction.toString().padStart(2, '0')}"
}

fun Currency.format(minor: Long): String {
    val abs = kotlin.math.abs(minor)
    val fraction = abs % 100
    return buildString {
        if (minor < 0) append('−')
        append(symbol)
        append(group((abs / 100).toString(), lakhGrouping))
        if (fraction != 0L) append('.').append(fraction.toString().padStart(2, '0'))
    }
}

/** Western 1,234,567 or South Asian 12,34,567 grouping. */
private fun group(digits: String, lakh: Boolean): String {
    if (digits.length <= 3) return digits
    val head = digits.dropLast(3).reversed().chunked(if (lakh) 2 else 3).joinToString(",").reversed()
    return "$head,${digits.takeLast(3)}"
}

/** Short axis label: K/M, or the K/L/Cr used with lakh grouping. */
fun Currency.formatCompact(minor: Long): String {
    val whole = minor / 100
    val units = if (lakhGrouping) {
        listOf(10_000_000L to "Cr", 100_000L to "L", 1_000L to "K")
    } else {
        listOf(1_000_000L to "M", 1_000L to "K")
    }
    val (size, suffix) = units.firstOrNull { whole >= it.first } ?: return "$symbol$whole"
    val tenths = whole * 10 / size
    return symbol + (if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}") + suffix
}

/** Smallest 1, 2, 4 or 6 × 10ⁿ whole amount covering [minor], so half of it is also a round axis label. */
fun niceCeiling(minor: Long): Long {
    var step = 1_000L
    while (true) {
        listOf(1, 2, 4, 6).forEach { if (step * it >= minor) return step * it }
        step *= 10
    }
}
