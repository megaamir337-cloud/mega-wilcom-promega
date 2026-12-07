package com.example.util

import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Locale-safe numeric parsing and formatting helpers so Arabic-Indic digits (٠١٢٣٤٥٦٧٨٩),
 * Eastern Arabic-Indic digits (۰۱۲۳۴۵۶۷۸۹), Arabic decimal separator (٫), and commas (,)
 * always parse reliably into Float without silently falling back to 1.0x.
 */
object LocaleNumberUtils {

    fun normalizeNumericInput(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
                '\u066B', ',' -> sb.append('.')
                '\u066C', '\u200E', '\u200F', ' ', '\t', '\n' -> Unit
                '\u2212' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun parseLocalizedFloat(raw: String): Float? {
        val normalized = normalizeNumericInput(raw).trim()
        if (normalized.isEmpty()) return null
        val direct = normalized.toFloatOrNull()
        if (direct != null && direct.isFinite()) return direct

        // Fallback if multiple dots somehow appeared (treat earlier dots as thousands separators)
        val lastDot = normalized.lastIndexOf('.')
        if (lastDot > 0) {
            val cleaned = buildString {
                normalized.forEachIndexed { idx, c ->
                    if (c != '.' || idx == lastDot) append(c)
                }
            }
            val parsed = cleaned.toFloatOrNull()
            if (parsed != null && parsed.isFinite()) return parsed
        }
        return null
    }

    fun formatDecimal(value: Float, decimals: Int = 1): String {
        val safe = if (value.isFinite()) value else 0f
        val d = decimals.coerceIn(0, 4)
        if (d == 0) return safe.roundToInt().toString()
        val factor = 10.0.pow(d.toDouble())
        val rounded = (safe.toDouble() * factor).roundToInt() / factor
        return String.format(Locale.US, "%.${d}f", rounded)
    }
}
