package barsikbarbosik.midisquirrel

object SysexParser {
    /** Largest value a knob can send: two 7-bit data bytes (`vl vh`). */
    const val MAX_VALUE = 16383

    /**
     * Builds SysEx bytes from a space-separated hex template. Placeholders (case-insensitive):
     * - `vv` (or `%V`): [value] as one byte,
     * - `vl` / `vh`: low / high 7 bits of [value] (values up to 16383 as two data bytes, LSB first or
     *   in whatever order the device wants, e.g. Zoom pedals: `... vl vh F7`).
     * Returns null if the template is invalid (see [check]) or a byte ends up out of 0..255.
     */
    fun build(template: String, value: Int): ByteArray? {
        if (template.isBlank()) return null
        val bytes = tokens(template).map { token ->
            val v = when (token.lowercase()) {
                "vv", "%v" -> value
                "vl" -> value and 0x7F
                "vh" -> (value shr 7) and 0x7F
                else -> token.toIntOrNull(16)
            }
            if (v == null || v !in 0..255) return null
            v.toByte()
        }
        return bytes.toByteArray()
    }

    /**
     * Problem with a template, for the settings screen, or null if it is fine (blank = no SysEx = fine).
     * [maxValue]: the knob's largest value, to warn when `vv` would leave the 0..127 data byte range.
     */
    fun check(template: String, maxValue: Int, requireValue: Boolean = true): String? {
        if (template.isBlank()) return null
        val tokens = tokens(template)
        val bad = tokens.firstOrNull { t ->
            t.lowercase() !in setOf("vv", "%v", "vl", "vh") && (t.length > 2 || t.toIntOrNull(16) == null)
        }
        return when {
            bad != null -> "\"$bad\" is not a hex byte or a placeholder (vv, vl, vh)"
            !tokens.first().equals("F0", ignoreCase = true) -> "A SysEx message starts with F0"
            !tokens.last().equals("F7", ignoreCase = true) -> "A SysEx message ends with F7"
            requireValue && tokens.none { it.lowercase() in setOf("vv", "%v", "vl", "vh") } -> "No value placeholder: the control's value isn't sent (vv, or vl vh)"
            maxValue > 127 && tokens.any { it.lowercase() in setOf("vv", "%v") } ->
                "Max is above 127: vv can only carry 0\u2013127, use vl vh (two bytes) instead"
            else -> null
        }
    }

    private fun tokens(template: String) = template.trim().split(Regex("\\s+"))
}
