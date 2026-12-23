package barsikbarbosik.midisquirrel

/** USB-MIDI 1.0 as plain bytes: finding the MIDI interface and translating event packets. No Android types. */

data class UsbEndpointInfo(
    val address: Int, // bit 7 set: device to host
    val attributes: Int,
    val maxPacketSize: Int,
    val interval: Int,
    val cables: Int = 1 // embedded jacks = virtual cables carried by this endpoint
)

/** The MIDIStreaming interface of a device; either direction may be missing. */
data class UsbMidiInterface(
    val id: Int,
    val alternateSetting: Int,
    val input: UsbEndpointInfo?,  // the device's MIDI out: we read it
    val output: UsbEndpointInfo?  // the device's MIDI in: we write to it
)

object UsbMidiDescriptors {
    private const val INTERFACE = 4
    private const val ENDPOINT = 5
    private const val CS_ENDPOINT = 0x25
    private const val AUDIO = 1
    private const val MIDI_STREAMING = 3

    /**
     * The first MIDIStreaming interface with an endpoint in the raw descriptors, or null. Read from the raw
     * bytes because Android 5 sometimes reports a device with no interfaces at all.
     */
    fun find(raw: ByteArray): UsbMidiInterface? {
        var id = -1
        var alternate = 0
        var input: UsbEndpointInfo? = null
        var output: UsbEndpointInfo? = null
        var lastWasInput: Boolean? = null // the endpoint a class-specific descriptor belongs to
        var i = 0
        while (i + 1 < raw.size) {
            fun at(offset: Int) = raw[i + offset].toInt() and 0xFF
            val length = at(0)
            if (length < 2 || i + length > raw.size) break
            when (at(1)) {
                INTERFACE -> if (length >= 9) {
                    if (input != null || output != null) break // done with the MIDI interface
                    val midi = at(5) == AUDIO && at(6) == MIDI_STREAMING
                    id = if (midi) at(2) else -1
                    alternate = at(3)
                    lastWasInput = null
                }
                ENDPOINT -> if (id >= 0 && length >= 7) {
                    val endpoint = UsbEndpointInfo(at(2), at(3), at(4) or (at(5) shl 8), at(6))
                    val isInput = endpoint.address and 0x80 != 0
                    if (isInput && input == null) input = endpoint
                    if (!isInput && output == null) output = endpoint
                    lastWasInput = isInput
                }
                CS_ENDPOINT -> if (length >= 4) {
                    val cables = at(3)
                    if (cables > 0) when (lastWasInput) {
                        true -> input = input?.copy(cables = cables)
                        false -> output = output?.copy(cables = cables)
                        null -> Unit
                    }
                }
            }
            i += length
        }
        return if (input == null && output == null) null else UsbMidiInterface(id, alternate, input, output)
    }
}

object UsbMidiPackets {
    /** MIDI bytes carried by a 4-byte event packet, by its Code Index Number (0 and 1 are reserved). */
    private val LENGTH = intArrayOf(0, 0, 2, 3, 3, 1, 2, 3, 3, 3, 3, 3, 2, 2, 3, 1)

    /**
     * The MIDI byte stream of cable 0 (the device's first port) in one bulk read of [length] bytes, or an empty
     * array. A read naming a cable the device doesn't have is dropped whole: it is garbage (an Akai MPK mini
     * answered its first read after opening with 64 random bytes).
     */
    fun decode(buffer: ByteArray, length: Int, cables: Int): ByteArray {
        val out = ByteArray(length.coerceAtLeast(0) / 4 * 3)
        var size = 0
        var i = 0
        while (i + 3 < length) {
            val header = buffer[i].toInt() and 0xFF
            val cable = header shr 4
            if (cable >= cables) return ByteArray(0)
            if (cable == 0) for (b in 1..LENGTH[header and 0x0F]) out[size++] = buffer[i + b]
            i += 4
        }
        return out.copyOf(size)
    }

    /** Event packets (cable 0) for [msg]: one or more complete MIDI messages. */
    fun encode(msg: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun packet(cin: Int, data: ByteArray, from: Int, count: Int) {
            out.write(cin)
            for (i in 0 until 3) out.write(if (i < count) data[from + i].toInt() else 0)
        }
        MidiFrameParser { m, offset, count, _ ->
            val status = m[offset].toInt() and 0xFF
            if (status == 0xF0) {
                var at = 0
                while (count - at > 3) { // SysEx starts or continues
                    packet(0x4, m, offset + at, 3)
                    at += 3
                }
                packet(0x4 + (count - at), m, offset + at, count - at) // ends with 1, 2 or 3 bytes: 5, 6, 7
            } else {
                val cin = when {
                    status < 0xF0 -> status shr 4
                    status >= 0xF8 -> 0xF
                    count == 3 -> 0x3 // Song Position
                    count == 2 -> 0x2 // MTC Quarter Frame, Song Select
                    else -> 0x5       // Tune Request
                }
                packet(cin, m, offset, count)
            }
        }.feed(msg, 0, msg.size, 0)
        return out.toByteArray()
    }
}
