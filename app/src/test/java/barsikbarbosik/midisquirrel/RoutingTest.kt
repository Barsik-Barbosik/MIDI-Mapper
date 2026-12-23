package barsikbarbosik.midisquirrel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    // ---- device names ----

    @Test fun stableNameDropsPerPlugCounter() {
        assertEquals("ZOOM 1 Series MIDI 1.0", stableName("ZOOM 1 Series#645 MIDI 1.0"))
        assertEquals(stableName("Casio#3"), stableName("Casio#17"))
        assertEquals("", stableName(null))
    }

    // ---- roles ----

    @Test fun pairRoutesOnlyThePickedDevices() {
        val r = Roles("Casio", "Zoom")
        assertTrue(r.isSource("Casio", hardware = true))
        assertFalse(r.isTarget("Casio", hardware = true))
        assertTrue(r.isTarget("Zoom", hardware = true))
        assertFalse(r.isSource("Other", hardware = true))
        assertFalse(r.isTarget("Other", hardware = true))
    }

    @Test fun pickMatchesAReplugggedDevice() =
        assertTrue(Roles("Casio#1", "Zoom").isSource("Casio#2", hardware = true))

    @Test fun hubMakesEveryHardwareDeviceBoth() {
        val r = Roles(null, null)
        assertTrue(r.isHub)
        assertTrue(r.isSource("Casio", hardware = true))
        assertTrue(r.isTarget("Casio", hardware = true))
    }

    @Test fun anyMeansHardwareOnly() {
        val r = Roles(null, null)
        assertFalse(r.isSource("Some app's virtual port", hardware = false))
        assertFalse(r.isTarget("Some app's virtual port", hardware = false))
    }

    @Test fun anySourceLeavesOutThePickedTarget() {
        val r = Roles(null, "Zoom")
        assertTrue(r.isSource("Casio", hardware = true))
        assertFalse(r.isSource("Zoom", hardware = true)) // it would feed itself
        assertTrue(r.isTarget("Zoom", hardware = true))
        assertFalse(r.isTarget("Casio", hardware = true))
    }

    @Test fun anyTargetLeavesOutThePickedSource() {
        val r = Roles("Casio", null)
        assertTrue(r.isTarget("Zoom", hardware = true))
        assertFalse(r.isTarget("Casio", hardware = true))
    }

    @Test fun aPickedVirtualDeviceStillMatchesByName() =
        assertTrue(Roles("Synth app", "Zoom").isSource("Synth app", hardware = false))

    // ---- echo guard ----

    @Test fun identicalMessageBackWithinWindowIsEcho() {
        val g = EchoGuard(windowMs = 50)
        g.recordSent(b(0x90, 60, 100), now = 1000)
        assertTrue(g.isEcho(b(0x90, 60, 100), now = 1030))
    }

    @Test fun eachSentCopyCancelsOneEcho() {
        val g = EchoGuard(windowMs = 50)
        g.recordSent(b(0x90, 60, 100), now = 1000)
        assertTrue(g.isEcho(b(0x90, 60, 100), now = 1010))
        assertFalse(g.isEcho(b(0x90, 60, 100), now = 1020)) // a real second press
    }

    @Test fun lateOrDifferentMessageIsNotEcho() {
        val g = EchoGuard(windowMs = 50)
        g.recordSent(b(0x90, 60, 100), now = 1000)
        assertFalse(g.isEcho(b(0x90, 61, 100), now = 1010))
        assertFalse(g.isEcho(b(0x90, 60, 100), now = 1100))
    }

    @Test fun historyIsBounded() {
        val g = EchoGuard(windowMs = 1000, history = 2)
        g.recordSent(b(0xB0, 1, 1), now = 0)
        g.recordSent(b(0xB0, 1, 2), now = 0)
        g.recordSent(b(0xB0, 1, 3), now = 0)
        assertFalse(g.isEcho(b(0xB0, 1, 1), now = 1)) // pushed out
        assertTrue(g.isEcho(b(0xB0, 1, 3), now = 1))
    }

    // ---- held notes ----

    private fun hex(m: ByteArray) = m.joinToString(" ") { "%02X".format(it) }

    @Test fun releasesWhatTheSenderLeftHanging() {
        val h = HeldNotes()
        h.track(fromId = 1, toId = 2, msg = b(0x91, 60, 100))
        h.track(1, 2, b(0x91, 64, 100))
        h.track(1, 2, b(0x81, 64, 0))       // released normally
        h.track(1, 2, b(0xB1, 64, 127))     // sustain down
        val offs = h.release(1).map { (to, m) -> "$to: ${hex(m)}" }.toSet()
        assertEquals(setOf("2: 81 3C 00", "2: B1 40 00"), offs)
        assertTrue(h.release(1).isEmpty())  // forgotten after release
    }

    @Test fun noteOnWithVelocityZeroIsARelease() {
        val h = HeldNotes()
        h.track(1, 2, b(0x90, 60, 100))
        h.track(1, 2, b(0x90, 60, 0))
        assertTrue(h.release(1).isEmpty())
    }

    @Test fun sustainUpIsARelease() {
        val h = HeldNotes()
        h.track(1, 2, b(0xB0, 64, 127))
        h.track(1, 2, b(0xB0, 64, 0))
        assertTrue(h.release(1).isEmpty())
    }

    @Test fun releaseIsPerSenderAndPerReceiver() {
        val h = HeldNotes()
        h.track(1, 2, b(0x90, 60, 100))
        h.track(1, 3, b(0x90, 60, 100))
        h.track(4, 2, b(0x90, 62, 100))
        assertEquals(setOf(2, 3), h.release(1).map { it.first }.toSet())
        assertEquals(setOf(4), h.senders)
    }

    @Test fun goneReceiverIsForgotten() {
        val h = HeldNotes()
        h.track(1, 2, b(0x90, 60, 100))
        h.track(1, 3, b(0x90, 60, 100))
        h.forgetReceiver(2)
        assertEquals(listOf(3), h.release(1).map { it.first })
    }

    @Test fun otherMessagesAreNotTracked() {
        val h = HeldNotes()
        h.track(1, 2, b(0xB0, 7, 100))   // volume CC
        h.track(1, 2, b(0xC0, 5))        // program change (2 bytes)
        assertTrue(h.release(1).isEmpty())
    }

    // ---- panic ----

    @Test fun panicCoversAll16Channels() {
        val p = panicBurst()
        assertEquals(16 * 9, p.size)
        for (ch in 0 until 16) {
            val i = ch * 9
            val st = (0xB0 or ch).toByte()
            assertArrayEquals(b(0, 0, 0).also { it[0] = st; it[1] = 64 }, p.copyOfRange(i, i + 3))
            assertArrayEquals(b(0, 120, 0).also { it[0] = st }, p.copyOfRange(i + 3, i + 6))
            assertArrayEquals(b(0, 123, 0).also { it[0] = st }, p.copyOfRange(i + 6, i + 9))
        }
    }

    // ---- knob mapping ----

    private fun knob(min: Int = 0, max: Int = 127, cc: Int? = 74, channel: Int? = null, scale: Boolean = false) =
        ControlSettings(name = "k", minValue = min, maxValue = max, sysex = "", cc = cc, channel = channel, scale = scale)

    @Test fun ccMatchesOnAnyChannelByDefault() {
        assertTrue(ControlMapping.matches(knob(), cc = 74, channel = 1))
        assertTrue(ControlMapping.matches(knob(), cc = 74, channel = 16))
        assertFalse(ControlMapping.matches(knob(), cc = 75, channel = 1))
        assertFalse(ControlMapping.matches(knob(cc = null), cc = 74, channel = 1))
    }

    @Test fun ccMatchesOnlyItsChannelWhenSet() {
        assertTrue(ControlMapping.matches(knob(channel = 2), cc = 74, channel = 2))
        assertFalse(ControlMapping.matches(knob(channel = 2), cc = 74, channel = 1))
    }

    @Test fun withoutScalingTheValueIsUnchanged() =
        assertEquals(100, ControlMapping.knobValue(knob(max = 30), 100))

    @Test fun scalingCoversTheWholeRange() {
        val k = knob(min = 0, max = 30, scale = true)
        assertEquals(0, ControlMapping.knobValue(k, 0))
        assertEquals(15, ControlMapping.knobValue(k, 64))
        assertEquals(30, ControlMapping.knobValue(k, 127))
    }

    @Test fun scalingToAWideRange() =
        assertEquals(16383, ControlMapping.knobValue(knob(max = 16383, scale = true), 127))

    @Test fun scalingAnInvertedKnob() {
        val k = knob(min = 127, max = 0, scale = true)
        assertEquals(127, ControlMapping.knobValue(k, 0))
        assertEquals(0, ControlMapping.knobValue(k, 127))
    }

    @Test fun clampWorksBothWays() {
        assertEquals(30, ControlMapping.clamp(knob(min = 0, max = 30), 100))
        assertEquals(30, ControlMapping.clamp(knob(min = 30, max = 0), 100)) // inverted: no exception
        assertEquals(0, ControlMapping.clamp(knob(min = 30, max = 0), -5))
    }
}
