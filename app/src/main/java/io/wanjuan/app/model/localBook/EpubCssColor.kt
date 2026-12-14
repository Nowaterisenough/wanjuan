package io.wanjuan.app.model.localBook

import android.graphics.Color
import java.util.Locale

internal fun String.trimMatchingQuote(): String {
    val clean = trim()
    if (clean.length >= 2) {
        val first = clean.first()
        val last = clean.last()
        if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
            return clean.substring(1, clean.lastIndex)
        }
    }
    return clean
}

internal fun String.extractCssColor(): String? {
    val clean = trim()
    if (clean.startsWith("#") || clean.startsWith("rgb", true)) return clean
    val parts = clean.split(' ', ',', '/')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    return parts.firstOrNull { part ->
        part.startsWith("#") || part.startsWith("rgb", true) || part.toNamedCssColor() != null
    }
}

internal fun String.toEpubCssColor(): Int? = trimMatchingQuote().parseEpubColor()

internal fun String.parseEpubColor(): Int? {
    if (startsWith("rgb", ignoreCase = true)) return parseRgbCssColor()
    val hex = if (startsWith("#")) normalizeHexColor() else toNamedCssColor() ?: return null
    return runCatching { Color.parseColor(hex) }.getOrNull()
}

private fun String.normalizeHexColor(): String {
    val hex = trim().removePrefix("#")
    return when (hex.length) {
        3, 4 -> "#" + hex.map { "$it$it" }.joinToString("")
        else -> "#$hex"
    }
}

private fun String.parseRgbCssColor(): Int? {
    val start = indexOf('(')
    val end = lastIndexOf(')')
    if (start < 0 || end <= start) return null
    val parts = substring(start + 1, end)
        .split(',', ' ', '/')
        .map { it.trim() }
        .filter { it.isNotBlank() }
    if (parts.size < 3) return null
    fun component(value: String): Int {
        return if (value.endsWith("%")) {
            ((value.dropLast(1).toFloatOrNull() ?: 0f) * 2.55f).toInt()
        } else {
            value.toFloatOrNull()?.toInt() ?: 0
        }.coerceIn(0, 255)
    }
    val alpha = parts.getOrNull(3)?.let { value ->
        if (value.endsWith("%")) {
            ((value.dropLast(1).toFloatOrNull() ?: 100f) * 2.55f).toInt()
        } else {
            ((value.toFloatOrNull() ?: 1f) * 255f).toInt()
        }
    } ?: 255
    return Color.argb(alpha.coerceIn(0, 255), component(parts[0]), component(parts[1]), component(parts[2]))
}

private fun String.toNamedCssColor(): String? {
    return when (lowercase(Locale.ROOT)) {
        "black" -> "#000000"
        "white" -> "#FFFFFF"
        "red" -> "#FF0000"
        "green" -> "#008000"
        "blue" -> "#0000FF"
        "cyan", "aqua" -> "#00FFFF"
        "magenta", "fuchsia" -> "#FF00FF"
        "yellow" -> "#FFFF00"
        "gray", "grey" -> "#808080"
        "silver" -> "#C0C0C0"
        "maroon" -> "#800000"
        "purple" -> "#800080"
        "teal" -> "#008080"
        "navy" -> "#000080"
        "orange" -> "#FFA500"
        "transparent" -> "#00000000"
        else -> null
    }
}
