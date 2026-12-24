package uz.yordamchi.quyon.brain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Turns numbers into Uzbek words so that TTS reads times, dates and math results
 * naturally even when the device voice does not handle digits well.
 */
object UzbekNumbers {

    private val ones = arrayOf(
        "nol", "bir", "ikki", "uch", "to'rt", "besh", "olti", "yetti", "sakkiz", "to'qqiz"
    )
    private val tens = arrayOf(
        "", "o'n", "yigirma", "o'ttiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "to'qson"
    )
    private val ordinals = mapOf(
        "nol" to "nolinchi",
        "bir" to "birinchi",
        "ikki" to "ikkinchi",
        "uch" to "uchinchi",
        "to'rt" to "to'rtinchi",
        "besh" to "beshinchi",
        "olti" to "oltinchi",
        "yetti" to "yettinchi",
        "sakkiz" to "sakkizinchi",
        "to'qqiz" to "to'qqizinchi",
        "o'n" to "o'ninchi",
        "yigirma" to "yigirmanchi",
        "o'ttiz" to "o'ttizinchi",
        "qirq" to "qirqinchi",
        "ellik" to "ellikinchi",
        "oltmish" to "oltmishinchi",
        "yetmish" to "yetmishinchi",
        "sakson" to "saksoninchi",
        "to'qson" to "to'qsoninchi",
        "yuz" to "yuzinchi",
        "ming" to "minginchi",
        "million" to "millioninchi",
        "milliard" to "milliardinchi"
    )

    /** Cardinal number in words: 2026 -> "ikki ming yigirma olti". */
    fun words(value: Long): String {
        if (value == 0L) return "nol"
        val negative = value < 0
        var n = if (negative) -value else value
        val sb = StringBuilder()

        val milliard = n / 1_000_000_000L
        n %= 1_000_000_000L
        val million = n / 1_000_000L
        n %= 1_000_000L
        val thousand = n / 1_000L
        n %= 1_000L

        if (milliard > 0L) sb.append(groupWords(milliard.toInt())).append(" milliard")
        if (million > 0L) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(groupWords(million.toInt())).append(" million")
        }
        if (thousand > 0L) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(groupWords(thousand.toInt())).append(" ming")
        }
        if (n > 0L) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(groupWords(n.toInt()))
        }
        val body = sb.toString()
        return if (negative) "minus $body" else body
    }

    /** 1..999 */
    private fun groupWords(num: Int): String {
        if (num == 0) return ""
        val sb = StringBuilder()
        val hundreds = num / 100
        val rest = num % 100
        if (hundreds > 0) {
            if (hundreds > 1) sb.append(ones[hundreds]).append(' ')
            sb.append("yuz")
        }
        if (rest > 0) {
            if (sb.isNotEmpty()) sb.append(' ')
            val t = rest / 10
            val o = rest % 10
            var added = false
            if (t > 0) {
                sb.append(tens[t])
                added = true
            }
            if (o > 0) {
                if (added) sb.append(' ')
                sb.append(ones[o])
            }
        }
        return sb.toString()
    }

    /** Ordinal: 2026 -> "ikki ming yigirma oltinchi". */
    fun ordinal(value: Long): String {
        val parts = words(value).split(' ')
        val ord = ordinals[parts.last()] ?: parts.last()
        return (parts.dropLast(1) + ord).joinToString(" ")
    }

    /** Day-of-month form: 24 -> "yigirma to'rti", 2 -> "ikkisi". */
    fun possessive(value: Long): String {
        val parts = words(value).split(' ')
        val last = parts.last()
        val exception = mapOf(
            "ellik" to "elligi",
            "yigirma" to "yigirmasi",
            "ikki" to "ikkisi"
        )
        val changed = when {
            exception.containsKey(last) -> exception.getValue(last)
            last.endsWith("a") || last.endsWith("e") || last.endsWith("i") ||
                last.endsWith("o") || last.endsWith("u") || last.endsWith("'") -> last + "si"
            else -> last + "i"
        }
        return (parts.dropLast(1) + changed).joinToString(" ")
    }

    /** Human friendly number for the chat bubble: 5.0 -> "5", 2.50 -> "2.5". */
    fun format(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "?"
        val safe = if (kotlin.math.abs(value) < 1e-12) 0.0 else value
        val bd = BigDecimal.valueOf(safe)
            .setScale(4, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return bd.toPlainString()
    }

    /** Number for TTS: 2.5 -> "ikki nuqta besh", -7 -> "minus yetti". */
    fun decimalSpeech(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "noma'lum son"
        val plain = BigDecimal.valueOf(value)
            .setScale(6, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
        val negative = plain.startsWith("-")
        val body = if (negative) plain.substring(1) else plain
        val parts = body.split('.')
        val intPart = parts[0].toLongOrNull() ?: 0L
        val sb = StringBuilder()
        if (negative) sb.append("minus ")
        sb.append(words(intPart))
        if (parts.size > 1 && parts[1].isNotEmpty()) {
            sb.append(" nuqta")
            for (ch in parts[1]) {
                val d = ch - '0'
                if (d in 0..9) sb.append(' ').append(ones[d])
            }
        }
        return sb.toString()
    }
}
