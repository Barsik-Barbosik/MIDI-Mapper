package barsikbarbosik.midimapper

object SysexParser {
    /**
     * Builds SysEx bytes from a space-separated hex template.
     * The placeholder `vv` (or `%V`) is replaced by [value] as one hex byte.
     * Returns null if the template contains invalid tokens or a byte out of 0..255.
     */
    fun build(template: String, value: Int): ByteArray? {
        if (template.isBlank()) return null
        val bytes = template.trim().split(Regex("\\s+")).map { token ->
            val v = when {
                token.equals("vv", ignoreCase = true) || token.equals("%V", ignoreCase = true) -> value
                else -> token.toIntOrNull(16)
            }
            if (v == null || v !in 0..255) return null
            v.toByte()
        }
        return bytes.toByteArray()
    }
}
