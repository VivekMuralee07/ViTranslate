package com.vitranslate.camera

import com.vitranslate.core.Language
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** A price read from a sign. */
data class Price(val amount: Double, val currency: String, val raw: String)

/** Currencies the app knows: code, the symbol it is shown with, and whether cents are written. */
enum class Money(val code: String, val symbol: String, val englishName: String, val cents: Boolean = true) {
    INR("INR", "₹", "Indian rupee", cents = false),
    USD("USD", "$", "US dollar"),
    EUR("EUR", "€", "Euro"),
    GBP("GBP", "£", "British pound"),
    TWD("TWD", "NT$", "New Taiwan dollar", cents = false),
    JPY("JPY", "¥", "Japanese yen", cents = false),
    KRW("KRW", "₩", "South Korean won", cents = false),
    CNY("CNY", "CN¥", "Chinese yuan"),
    HKD("HKD", "HK$", "Hong Kong dollar"),
    THB("THB", "฿", "Thai baht", cents = false),
    AED("AED", "AED ", "UAE dirham"),
    SAR("SAR", "SAR ", "Saudi riyal"),
    SGD("SGD", "S$", "Singapore dollar"),
    MYR("MYR", "RM", "Malaysian ringgit"),
    AUD("AUD", "A$", "Australian dollar"),
    CAD("CAD", "C$", "Canadian dollar"),
    CHF("CHF", "CHF ", "Swiss franc"),
    MXN("MXN", "MX$", "Mexican peso"),
    ;

    fun format(amount: Double): String {
        val pattern = if (!cents || abs(amount) >= 100) "#,##0" else "#,##0.00"
        return symbol + DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(amount)
    }

    companion object {
        fun of(code: String): Money? = entries.firstOrNull { it.code == code }

        /** The phone's own currency, else one that fits the owner's language. */
        fun home(locale: Locale, near: Language): Money {
            val byLocale = runCatching { java.util.Currency.getInstance(locale).currencyCode }.getOrNull()?.let(::of)
            return byLocale ?: when (near) {
                Language.HINDI -> INR
                Language.MANDARIN_TAIWAN -> TWD
                Language.JAPANESE -> JPY
                Language.KOREAN -> KRW
                Language.SPANISH, Language.FRENCH, Language.GERMAN, Language.ITALIAN -> EUR
                Language.THAI -> THB
                Language.ARABIC -> AED
                Language.ENGLISH -> USD
            }
        }
    }
}

object Prices {
    private const val AMOUNT = """(\d{1,3}(?:[.,\u00A0 ]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)"""

    /** Marks written before the amount, longest first so "NT$" wins over "$". */
    private val before = listOf(
        "NT\\$" to "TWD", "NTD" to "TWD", "US\\$" to "USD", "HK\\$" to "HKD", "S\\$" to "SGD", "A\\$" to "AUD",
        "C\\$" to "CAD", "MX\\$" to "MXN", "RM" to "MYR", "USD" to "USD", "EUR" to "EUR", "GBP" to "GBP", "INR" to "INR",
        "JPY" to "JPY", "KRW" to "KRW", "THB" to "THB", "TWD" to "TWD", "CNY" to "CNY", "RMB" to "CNY", "AED" to "AED",
        "SAR" to "SAR", "CHF" to "CHF", "Rs\\.?" to "INR", "रु\\.?" to "INR", "₹" to "INR", "€" to "EUR", "£" to "GBP",
        "₩" to "KRW", "฿" to "THB", "[¥￥]" to "YEN", "\\$" to "DOLLAR",
    )

    /** Marks written after the amount. */
    private val after = listOf(
        "元" to "YUAN", "块" to "YUAN", "圓" to "YUAN", "円" to "JPY", "원" to "KRW", "บาท" to "THB", "€" to "EUR",
        "[¥￥]" to "YEN", "درهم" to "AED", "د\\.إ" to "AED", "ريال" to "SAR", "ر\\.س" to "SAR", "AED" to "AED",
        "EUR" to "EUR", "USD" to "USD", "TWD" to "TWD", "JPY" to "JPY", "THB" to "THB", "INR" to "INR",
        "रुपये" to "INR", "रुपए" to "INR", "₹" to "INR",
    )

    private val beforeRe = Regex("(?<![A-Za-z])(" + before.joinToString("|") { it.first } + ")\\s?" + AMOUNT)
    private val afterRe = Regex(AMOUNT + "\\s?(" + after.joinToString("|") { it.first } + ")")

    /** Prices in [text], with ambiguous marks ($, ¥, 元) settled by the language it is written in. */
    fun find(text: String, language: Language?): List<Price> {
        val found = ArrayList<Pair<IntRange, Price>>()
        beforeRe.findAll(text).forEach { m ->
            val code = codeFor(m.groupValues[1], before, language) ?: return@forEach
            parse(m.groupValues[2])?.let { found += m.range to Price(it, code, m.value.trim()) }
        }
        afterRe.findAll(text).forEach { m ->
            if (found.any { it.first.first <= m.range.last && m.range.first <= it.first.last }) return@forEach
            val code = codeFor(m.groupValues[2], after, language) ?: return@forEach
            parse(m.groupValues[1])?.let { found += m.range to Price(it, code, m.value.trim()) }
        }
        return found.sortedBy { it.first.first }.map { it.second }
    }

    private fun codeFor(mark: String, table: List<Pair<String, String>>, language: Language?): String? {
        val code = table.firstOrNull { Regex(it.first).matches(mark) }?.second ?: return null
        return when (code) {
            "DOLLAR" -> when (language) {
                Language.MANDARIN_TAIWAN -> "TWD"
                Language.SPANISH -> "USD"
                else -> "USD"
            }
            "YEN" -> if (language == Language.MANDARIN_TAIWAN) "CNY" else "JPY"
            // This app's Chinese is Taiwan's, where 元 marks New Taiwan dollars.
            "YUAN" -> "TWD"
            else -> code
        }
    }

    /** "1,200" and "1.200" are twelve hundred; "4,50" and "4.50" are four and a half. */
    fun parse(raw: String): Double? {
        val s = raw.replace('\u00A0', ' ').replace(" ", "")
        val lastSep = s.indexOfLast { it == ',' || it == '.' }
        if (lastSep < 0) return s.toDoubleOrNull()
        val decimals = s.length - lastSep - 1
        val digitsOnly = s.filter { it.isDigit() }
        return if (decimals == 3) digitsOnly.toDoubleOrNull()
        else (s.substring(0, lastSep).filter { it.isDigit() } + "." + s.substring(lastSep + 1)).toDoubleOrNull()
    }
}

/** Exchange rates: units of each currency per US dollar. */
data class ExchangeRates(val perUsd: Map<String, Double>, val asOf: Long, val live: Boolean) {
    fun convert(amount: Double, from: String, to: String): Double? {
        val f = perUsd[from] ?: return null
        val t = perUsd[to] ?: return null
        return amount / f * t
    }

    /** "NT$120 ≈ ₹310" for each price not already in [home]. */
    fun notes(prices: List<Price>, home: Money): List<String> = prices.mapNotNull { p ->
        if (p.currency == home.code) return@mapNotNull null
        val converted = convert(p.amount, p.currency, home.code) ?: return@mapNotNull null
        val shown = Money.of(p.currency)?.format(p.amount) ?: p.raw
        "$shown ≈ ${home.format(converted)}"
    }

    companion object {
        /**
         * Rough rates shipped with the app, so prices convert before the first update. Replaced
         * by the day's rates whenever the camera opens with a connection.
         */
        val BUILT_IN = ExchangeRates(
            perUsd = mapOf(
                "USD" to 1.0, "INR" to 86.0, "EUR" to 0.88, "GBP" to 0.75, "TWD" to 30.5, "JPY" to 150.0, "KRW" to 1400.0,
                "CNY" to 7.15, "HKD" to 7.8, "THB" to 32.5, "AED" to 3.6725, "SAR" to 3.75, "SGD" to 1.29, "MYR" to 4.25,
                "AUD" to 1.53, "CAD" to 1.38, "CHF" to 0.8, "MXN" to 18.8,
            ),
            asOf = 0L,
            live = false,
        )
    }
}
