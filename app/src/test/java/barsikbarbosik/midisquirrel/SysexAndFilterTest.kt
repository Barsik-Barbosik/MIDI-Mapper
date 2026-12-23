package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SysexParserTest {
    private fun hex(b: ByteArray?) = b?.joinToString(" ") { "%02X".format(it) }

    @Test fun oneBytePlaceholder() {
        assertEquals("F0 7E 40 F7", hex(SysexParser.build("F0 7E vv F7", 64)))
        assertEquals("F0 7E 40 F7", hex(SysexParser.build("f0 7e %V f7", 64)))
    }

    @Test fun twoBytePlaceholdersLowFirst() {
        // 300 = 2 * 128 + 44
        assertEquals("F0 52 2C 02 F7", hex(SysexParser.build("F0 52 vl vh F7", 300)))
        assertEquals("F0 52 02 2C F7", hex(SysexParser.build("F0 52 VH VL F7", 300)))
        assertEquals("F0 7F 7F F7", hex(SysexParser.build("F0 vl vh F7", SysexParser.MAX_VALUE)))
    }

    @Test fun extraSpacesAreFine() =
        assertEquals("F0 01 F7", hex(SysexParser.build("  F0   01 F7 ", 0)))

    @Test fun invalidTemplatesSendNothing() {
        assertNull(SysexParser.build("", 1))
        assertNull(SysexParser.build("F0 XY F7", 1))
        assertNull(SysexParser.build("F0 100 F7", 1))
        assertNull(SysexParser.build("F0 vv F7", 300)) // one byte can't carry 300
    }

    @Test fun checkAcceptsGoodTemplates() {
        assertNull(SysexParser.check("", 127))
        assertNull(SysexParser.check("F0 52 00 6E 31 03 02 vl vh F7", 2000))
        assertNull(SysexParser.check("F0 7E vv F7", 127))
    }

    @Test fun checkExplainsProblems() {
        assertNotNull(SysexParser.check("F0 XY F7", 127))
        assertNotNull(SysexParser.check("F0 123 F7", 127))
        assertNotNull(SysexParser.check("52 vv F7", 127))       // no F0
        assertNotNull(SysexParser.check("F0 52 vv", 127))       // no F7
        assertNotNull(SysexParser.check("F0 52 00 F7", 127))    // no placeholder
        assertNotNull(SysexParser.check("F0 52 vv F7", 300))    // vv with Max above 127
    }
}

class DeviceFilterTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private val note = b(0x90, 60, 100)
    private val cc = b(0xB0, 7, 100)
    private val program = b(0xC0, 5)
    private val bend = b(0xE0, 0, 64)
    private val aftertouch = b(0xD0, 40)
    private val clock = b(0xF8)
    private val start = b(0xFA)
    private val songPos = b(0xF2, 0, 0)
    private val sysex = b(0xF0, 0x52, 0xF7)
    private val activeSensing = b(0xFE)

    @Test fun defaultPassesEverything() {
        val f = DeviceFilter()
        assertTrue(f.isDefault)
        listOf(note, cc, program, bend, aftertouch, clock, start, songPos, sysex, activeSensing)
            .forEach { assertTrue(f.passes(it)) }
        assertEquals("Everything passes", f.summary())
    }

    @Test fun eachTypeCanBeBlocked() {
        assertFalse(DeviceFilter(notes = false).passes(note))
        assertTrue(DeviceFilter(notes = false).passes(cc))
        assertFalse(DeviceFilter(cc = false).passes(cc))
        assertFalse(DeviceFilter(program = false).passes(program))
        assertFalse(DeviceFilter(pitch = false).passes(bend))
        assertFalse(DeviceFilter(pitch = false).passes(aftertouch))
        assertFalse(DeviceFilter(clock = false).passes(clock))
        assertFalse(DeviceFilter(clock = false).passes(start))
        assertFalse(DeviceFilter(clock = false).passes(songPos))
        assertFalse(DeviceFilter(sysex = false).passes(sysex))
    }

    @Test fun noteOffCountsAsNotes() = assertFalse(DeviceFilter(notes = false).passes(b(0x80, 60, 0)))

    @Test fun notSendingBlocksAll() {
        val f = DeviceFilter(send = false)
        listOf(note, cc, clock, sysex, activeSensing).forEach { assertFalse(f.passes(it)) }
    }

    @Test fun activeSensingAlwaysPassesWhileSending() =
        assertTrue(DeviceFilter(notes = false, cc = false, clock = false, sysex = false).passes(activeSensing))

    @Test fun summaryNamesWhatIsBlocked() {
        assertEquals("No notes, no clock", DeviceFilter(notes = false, clock = false).summary())
        assertEquals("Left out of the bridge", DeviceFilter(send = false, receive = false).summary())
        assertEquals("Receives nothing", DeviceFilter(receive = false).summary())
    }
}
