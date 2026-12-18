/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme.appearance

/**
 * Direction or geometry of a custom gradient fill.
 */
enum class GradientDirection(val key: String) {
    Vertical("vertical"),
    Horizontal("horizontal"),
    DiagonalTopLeft("diagonal_tl_br"),
    DiagonalTopRight("diagonal_tr_bl"),
    Radial("radial");

    companion object {
        fun fromKey(key: String?): GradientDirection =
            entries.find { it.key == key } ?: DiagonalTopLeft
    }
}

/**
 * How primary and secondary text colors should be chosen on top of themed surfaces.
 */
enum class TextContrastMode(val key: String) {
    /** Automatically picks dark or light ink using WCAG 2.1 contrast ratio. */
    Auto("auto"),

    /** Prefers dark ink, enforcing WCAG AA contrast if needed. */
    ForceDark("force_dark"),

    /** Prefers light ink, enforcing WCAG AA contrast if needed. */
    ForceLight("force_light"),

    /** Uses user-selected primary/secondary ink colors clamped to WCAG AA contrast. */
    CustomTinted("custom_tinted");

    companion object {
        fun fromKey(key: String?): TextContrastMode =
            entries.find { it.key == key } ?: Auto
    }
}

/**
 * A solid (1 color) or gradient (2–3 colors) surface fill stored as ARGB hex longs (e.g., 0xFFE8DEF8).
 */
data class GradientSpec(
    val colors: List<Long>,
    val direction: GradientDirection = GradientDirection.DiagonalTopLeft,
) {
    val isGradient: Boolean get() = colors.size > 1

    fun normalized(): GradientSpec {
        val valid = colors.take(3).map { it or 0xFF000000L }
        return copy(colors = valid.ifEmpty { listOf(0xFFFFFFFFL) })
    }

    fun reversed(): GradientSpec = copy(colors = colors.reversed())
}

/**
 * Complete persistent configuration for ElementX-Beep's Gboard-style appearance system.
 * When no custom appearance is active (stored value is `null`), Element X renders identically to stock.
 */
data class CustomAppearanceConfig(
    val presetId: String? = null,
    val name: String = "Custom",
    val isDarkNative: Boolean = false,
    val timelineFill: GradientSpec,
    val accentColor: Long,
    val appCanvasFill: GradientSpec? = null,
    val useAppCanvasGradient: Boolean = false,
    val outgoingBubbleFill: GradientSpec? = null,
    val incomingBubbleColor: Long? = null,
    val textContrastMode: TextContrastMode = TextContrastMode.Auto,
    val customPrimaryTextColor: Long? = null,
    val customSecondaryTextColor: Long? = null,
)

/**
 * Dependency-free, null-safe JSON encoder and decoder for [CustomAppearanceConfig].
 * Keeps `libraries:designsystem` free of extra serialization plugins and runs purely on the JVM.
 */
object CustomAppearanceCodec {
    private const val VERSION = 1

    fun encode(config: CustomAppearanceConfig): String {
        val sb = StringBuilder(256)
        sb.append('{')
        sb.append("\"v\":").append(VERSION)
        config.presetId?.let { sb.append(",\"presetId\":").append(quote(it)) }
        sb.append(",\"name\":").append(quote(config.name))
        sb.append(",\"isDarkNative\":").append(config.isDarkNative)
        sb.append(",\"timelineFill\":").append(encodeGradient(config.timelineFill))
        sb.append(",\"accentColor\":").append(config.accentColor)
        config.appCanvasFill?.let { sb.append(",\"appCanvasFill\":").append(encodeGradient(it)) }
        sb.append(",\"useAppCanvasGradient\":").append(config.useAppCanvasGradient)
        config.outgoingBubbleFill?.let { sb.append(",\"outgoingBubbleFill\":").append(encodeGradient(it)) }
        config.incomingBubbleColor?.let { sb.append(",\"incomingBubbleColor\":").append(it) }
        sb.append(",\"textContrastMode\":").append(quote(config.textContrastMode.key))
        config.customPrimaryTextColor?.let { sb.append(",\"customPrimaryTextColor\":").append(it) }
        config.customSecondaryTextColor?.let { sb.append(",\"customSecondaryTextColor\":").append(it) }
        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String?): CustomAppearanceConfig? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val root = MiniJsonParser(json).parseObject() ?: return null
            val timelineFill = parseGradient(root["timelineFill"] as? Map<*, *>) ?: return null
            val accentColor = (root["accentColor"] as? Number)?.toLong() ?: return null
            CustomAppearanceConfig(
                presetId = root["presetId"] as? String,
                name = (root["name"] as? String).orEmpty().ifBlank { "Custom" },
                isDarkNative = (root["isDarkNative"] as? Boolean) ?: false,
                timelineFill = timelineFill.normalized(),
                accentColor = accentColor or 0xFF000000L,
                appCanvasFill = parseGradient(root["appCanvasFill"] as? Map<*, *>)?.normalized(),
                useAppCanvasGradient = (root["useAppCanvasGradient"] as? Boolean) ?: false,
                outgoingBubbleFill = parseGradient(root["outgoingBubbleFill"] as? Map<*, *>)?.normalized(),
                incomingBubbleColor = (root["incomingBubbleColor"] as? Number)?.toLong()?.let { it or 0xFF000000L },
                textContrastMode = TextContrastMode.fromKey(root["textContrastMode"] as? String),
                customPrimaryTextColor = (root["customPrimaryTextColor"] as? Number)?.toLong()?.let { it or 0xFF000000L },
                customSecondaryTextColor = (root["customSecondaryTextColor"] as? Number)?.toLong()?.let { it or 0xFF000000L },
            )
        }.getOrNull()
    }

    private fun encodeGradient(spec: GradientSpec): String {
        val norm = spec.normalized()
        val colorsStr = norm.colors.joinToString(prefix = "[", postfix = "]") { it.toString() }
        return "{\"colors\":$colorsStr,\"dir\":${quote(norm.direction.key)}}"
    }

    private fun parseGradient(map: Map<*, *>?): GradientSpec? {
        if (map == null) return null
        val rawColors = map["colors"] as? List<*> ?: return null
        val colors = rawColors.mapNotNull { (it as? Number)?.toLong() }
        if (colors.isEmpty()) return null
        val dir = GradientDirection.fromKey(map["dir"] as? String)
        return GradientSpec(colors = colors, direction = dir)
    }

    private fun quote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?>? {
            skipWhitespace()
            if (peek() != '{') return null
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString() ?: return null
                skipWhitespace()
                if (peek() != ':') return null
                pos++
                skipWhitespace()
                map[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseArray(): List<Any?>? {
            if (peek() != '[') return null
            pos++
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                skipWhitespace()
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            return when (peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> if (src.startsWith("true", pos)) {
                    pos += 4
                    true
                } else {
                    null
                }
                'f' -> if (src.startsWith("false", pos)) {
                    pos += 5
                    false
                } else {
                    null
                }
                'n' -> if (src.startsWith("null", pos)) {
                    pos += 4
                    null
                } else {
                    null
                }
                else -> parseNumber()
            }
        }

        private fun parseString(): String? {
            if (peek() != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            return null
        }

        private fun parseNumber(): Long? {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos == start) return null
            return src.substring(start, pos).toLongOrNull()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? = if (pos < src.length) src[pos] else null
    }
}
