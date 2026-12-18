package com.anooppatel.cardtracker.sms

import com.anooppatel.cardtracker.engine.Paise
import com.anooppatel.cardtracker.engine.parseInr
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * A sender header split into its parts. In India a business SMS comes from a header like "VM-SBICRD-S":
 * 2 letters for the operator and region, the 6-character sender id, and a letter for the kind of message
 * (S service, T transactional, P promotional, G government). Phones may show only "SBICRD" or "VM-SBICRD".
 */
internal data class Header(val id: String, val kind: Char?)

/** The header's parts, or null for anything else, like a phone number. */
internal fun header(sender: String): Header? {
    val match = HEADER.matchEntire(sender.trim().uppercase(Locale.ROOT)) ?: return null
    return Header(match.groupValues[1], match.groupValues[2].firstOrNull())
}

private val HEADER = Regex("""(?:[A-Z]{2}-)?([A-Z0-9]{6})(?:-([A-Z]))?""")

/**
 * A day as banks write it: "01/10/26", "12/10/2026", "28-Sep-26", "03-NOV-26", "07-Oct-2026".
 * Two-digit years are 20xx. Null for anything else, or a day that doesn't exist like 31/02/26.
 */
internal fun smsDate(text: String): LocalDate? =
    DATE_FORMATS.firstNotNullOfOrNull { format -> runCatching { LocalDate.parse(text, format) }.getOrNull() }

private fun dateFormat(dayAndMonth: String, twoDigitYear: Boolean): DateTimeFormatter =
    DateTimeFormatterBuilder()
        .parseCaseInsensitive() // "NOV" and "Nov" alike
        .appendPattern(dayAndMonth)
        .apply { if (twoDigitYear) appendValueReduced(ChronoField.YEAR, 2, 2, 2000) else appendValue(ChronoField.YEAR, 4) }
        .toFormatter(Locale.ENGLISH)
        .withResolverStyle(ResolverStyle.STRICT) // 31/02 is refused, not turned into 28/02

private val DATE_FORMATS = listOf(
    dateFormat("d/M/", twoDigitYear = true),
    dateFormat("d/M/", twoDigitYear = false),
    dateFormat("d-MMM-", twoDigitYear = true),
    dateFormat("d-MMM-", twoDigitYear = false),
)

/** "3,595.00" or "0" as written in an SMS. Null if it isn't an amount. */
internal fun smsAmount(text: String): Paise? = parseInr(text)

// Pieces the templates are built from. Every repeat has an upper bound, so no message can make a
// template backtrack for long (a slow regex is a known way to freeze an app with a crafted message).

/** "Rs.", "Rs. ", "Rs ", "INR " or "₹" before an amount. */
internal const val RS = """(?:Rs\.?|INR|₹) ?"""

/** An amount: "407.90", "49,001.78", "0". */
internal const val AMOUNT = """([0-9][0-9,]{0,15}(?:\.[0-9]{1,2})?)"""

/** "01/10/26" or "12/10/2026". */
internal const val DAY_SLASH = """([0-9]{1,2}/[0-9]{1,2}/[0-9]{2,4})"""

/** "28-Sep-26" or "07-Oct-2026". */
internal const val DAY_NAMED = """([0-9]{1,2}-[A-Za-z]{3}-[0-9]{2,4})"""

/** The last 4 digits of a card. */
internal const val LAST4 = """([0-9]{4})"""

/** A merchant name: anything, up to 80 characters, as little as the rest of the template allows. */
internal const val NAME = """(.{1,80}?)"""
