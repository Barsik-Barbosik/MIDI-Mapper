package barsikbarbosik.midimapper

import android.media.midi.MidiReceiver

/**
 * Re-frames a device's raw byte stream into complete MIDI messages (status byte first) for [receiver].
 * The framing itself is [MidiFrameParser], plain Kotlin so it can be unit tested without Android.
 */
class MidiFramer(private val receiver: MidiReceiver) : MidiReceiver() {
    private val parser = MidiFrameParser { msg, offset, count, timestamp ->
        receiver.send(msg, offset, count, timestamp)
    }

    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) =
        parser.feed(msg, offset, count, timestamp)
}

/**
 * MIDI byte-stream framer: running status, realtime bytes (F8..FF, passed on at once, also in the middle of
 * another message), SysEx collected until F7, system common messages (which cancel running status).
 * [emit] gets each complete message; its array may be reused after the call, so copy it if kept.
 */
class MidiFrameParser(private val emit: (msg: ByteArray, offset: Int, count: Int, timestamp: Long) -> Unit) {
    private var runningStatus = 0
    private val buffer = ByteArray(1024)
    private var pos = 0

    fun feed(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
        for (i in offset until offset + count) {
            val b = msg[i].toInt() and 0xFF
            when {
                // realtime: one byte, may arrive anywhere (even inside SysEx), doesn't touch running status
                b >= 0xF8 -> emit(byteArrayOf(b.toByte()), 0, 1, timestamp)

                b == 0xF7 -> { // end of SysEx
                    if (runningStatus == 0xF0 && pos < buffer.size) {
                        buffer[pos++] = b.toByte()
                        emit(buffer, 0, pos, timestamp)
                    }
                    pos = 0
                    runningStatus = 0
                }

                b == 0xF6 -> { // Tune Request: complete on its own
                    emit(byteArrayOf(b.toByte()), 0, 1, timestamp)
                    pos = 0
                    runningStatus = 0
                }

                b == 0xF4 || b == 0xF5 -> { // undefined system common: ignore, and its data bytes
                    pos = 0
                    runningStatus = 0
                }

                b and 0x80 != 0 -> { // any other status byte starts a new message
                    runningStatus = b
                    pos = 0
                    if (b == 0xF0) buffer[pos++] = b.toByte() // keep F0 as first SysEx byte
                }

                runningStatus == 0 -> Unit // data byte without a status: ignore until a status byte arrives

                else -> {
                    if (pos >= buffer.size - 1) {
                        // overflow (e.g. unterminated SysEx): drop the message and resync
                        pos = 0
                        runningStatus = 0
                        continue
                    }
                    buffer[pos++] = b.toByte()

                    val needed = when (runningStatus) {
                        in 0x80..0xEF -> when (runningStatus and 0xF0) {
                            0xC0, 0xD0 -> 1 // Program Change, Channel Pressure
                            else -> 2       // Note Off/On, Poly Pressure, CC, Pitch Bend
                        }
                        0xF1 -> 1 // MTC Quarter Frame
                        0xF2 -> 2 // Song Position
                        0xF3 -> 1 // Song Select
                        0xF0 -> continue // SysEx data: keep collecting until F7
                        else -> continue
                    }

                    if (pos >= needed) {
                        val out = ByteArray(1 + needed)
                        out[0] = runningStatus.toByte()
                        System.arraycopy(buffer, 0, out, 1, needed)
                        emit(out, 0, out.size, timestamp)
                        pos = 0
                        // running status only exists for channel messages: system common ends it
                        if (runningStatus >= 0xF0) runningStatus = 0
                    }
                }
            }
        }
    }
}
