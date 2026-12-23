package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiFrameParserTest {
    /** Feeds [bytes] (in the given chunks) and returns the emitted messages as hex strings. */
    private fun frame(vararg chunks: IntArray): List<String> {
        val out = mutableListOf<String>()
        val parser = MidiFrameParser { msg, offset, count, _ ->
            out += msg.copyOfRange(offset, offset + count).joinToString(" ") { "%02X".format(it) }
        }
        for (chunk in chunks) {
            val b = ByteArray(chunk.size) { chunk[it].toByte() }
            parser.feed(b, 0, b.size, 0)
        }
        return out
    }

    private fun bytes(vararg b: Int) = b

    @Test fun noteOnIsOneMessage() =
        assertEquals(listOf("90 3C 64"), frame(bytes(0x90, 0x3C, 0x64)))

    @Test fun messageSplitAcrossChunks() =
        assertEquals(listOf("B0 4A 7F"), frame(bytes(0xB0), bytes(0x4A), bytes(0x7F)))

    @Test fun runningStatusRepeatsTheStatusByte() =
        assertEquals(
            listOf("90 3C 64", "90 3E 64", "90 3C 00"),
            frame(bytes(0x90, 0x3C, 0x64, 0x3E, 0x64, 0x3C, 0x00))
        )

    @Test fun twoByteChannelMessages() =
        assertEquals(listOf("C5 07", "D0 40", "C5 08"), frame(bytes(0xC5, 0x07, 0xD0, 0x40, 0xC5, 0x08)))

    @Test fun pitchBendHasTwoDataBytes() =
        assertEquals(listOf("E1 00 40"), frame(bytes(0xE1, 0x00, 0x40)))

    @Test fun dataWithoutStatusIsIgnored() =
        assertEquals(listOf("80 3C 40"), frame(bytes(0x3C, 0x40, 0x80, 0x3C, 0x40)))

    @Test fun sysexIsCollectedUntilF7() =
        assertEquals(listOf("F0 52 00 6E 31 F7"), frame(bytes(0xF0, 0x52, 0x00), bytes(0x6E, 0x31, 0xF7)))

    @Test fun realtimeInsideSysexPassesAtOnceAndSysexContinues() =
        assertEquals(listOf("F8", "F0 01 02 F7"), frame(bytes(0xF0, 0x01, 0xF8, 0x02, 0xF7)))

    @Test fun realtimeInsideChannelMessageKeepsRunningStatus() =
        assertEquals(listOf("F8", "90 3C 64", "90 3E 64"), frame(bytes(0x90, 0x3C, 0xF8, 0x64, 0x3E, 0x64)))

    @Test fun clockAndTransport() =
        assertEquals(listOf("FA", "F8", "FC"), frame(bytes(0xFA, 0xF8, 0xFC)))

    @Test fun songPositionAndSongSelect() =
        assertEquals(listOf("F2 10 02", "F3 05"), frame(bytes(0xF2, 0x10, 0x02, 0xF3, 0x05)))

    @Test fun tuneRequestIsPassedOn() =
        assertEquals(listOf("F6", "90 3C 64"), frame(bytes(0xF6, 0x90, 0x3C, 0x64)))

    @Test fun systemCommonCancelsRunningStatus() =
        // after Song Select, stray data bytes must not become more F3 (or earlier 90) messages
        assertEquals(listOf("90 3C 64", "F3 05"), frame(bytes(0x90, 0x3C, 0x64, 0xF3, 0x05, 0x06, 0x07)))

    @Test fun undefinedSystemCommonIsIgnoredWithItsData() =
        assertEquals(listOf("90 3C 64"), frame(bytes(0xF4, 0x01, 0x02, 0x90, 0x3C, 0x64)))

    @Test fun sysexInterruptedByStatusIsDropped() =
        assertEquals(listOf("90 3C 64"), frame(bytes(0xF0, 0x01, 0x02, 0x90, 0x3C, 0x64)))

    @Test fun unterminatedSysexOverflowResyncs() {
        val long = IntArray(2000) { if (it == 0) 0xF0 else 0x11 }
        assertEquals(listOf("B0 07 64"), frame(long, bytes(0xB0, 0x07, 0x64)))
    }
}
