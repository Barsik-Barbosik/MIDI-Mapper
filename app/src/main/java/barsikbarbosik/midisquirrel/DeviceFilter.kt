package barsikbarbosik.midisquirrel

import kotlinx.serialization.Serializable

/**
 * Per-device routing filter, keyed by the device's stable name and kept across configs (it describes the
 * hardware, e.g. "the Zoom never sends notes"). [send]/[receive] take the device out of the bridge in one
 * direction; the type flags say which kinds of messages it may send into the bridge.
 */
@Serializable
data class DeviceFilter(
    val send: Boolean = true,
    val receive: Boolean = true,
    val notes: Boolean = true,
    val cc: Boolean = true,
    val program: Boolean = true,
    val pitch: Boolean = true, // pitch bend, channel and poly aftertouch
    val clock: Boolean = true, // clock, start/stop/continue, song position/select, MTC
    val sysex: Boolean = true
) {
    val isDefault get() = this == DeviceFilter()

    /** True if a complete message [msg] (status byte first) from this device may enter the bridge. */
    fun passes(msg: ByteArray): Boolean {
        if (!send) return false
        val status = msg[0].toInt() and 0xFF
        return when {
            status < 0xF0 -> when (status and 0xF0) {
                0x80, 0x90 -> notes
                0xB0 -> cc
                0xC0 -> program
                else -> pitch // 0xA0 poly aftertouch, 0xD0 channel aftertouch, 0xE0 pitch bend
            }
            status == 0xF0 -> sysex
            status == 0xF1 || status == 0xF2 || status == 0xF3 || status == 0xF8 ||
                status == 0xFA || status == 0xFB || status == 0xFC -> clock
            else -> true // tune request, active sensing, reset
        }
    }

    /** Short summary for lists, e.g. "No notes, no clock". */
    fun summary(): String = when {
        !send && !receive -> "Left out of the bridge"
        else -> listOfNotNull(
            if (!send) "sends nothing" else null,
            if (!receive) "receives nothing" else null,
            if (send && !notes) "no notes" else null,
            if (send && !cc) "no CC" else null,
            if (send && !program) "no program changes" else null,
            if (send && !pitch) "no pitch bend / aftertouch" else null,
            if (send && !clock) "no clock" else null,
            if (send && !sysex) "no SysEx" else null
        ).joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Everything passes" }
    }
}
