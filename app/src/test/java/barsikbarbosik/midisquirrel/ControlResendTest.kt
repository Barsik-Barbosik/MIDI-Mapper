package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlResendTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
    private fun knob(sysex: String, min: Int = 0, max: Int = 127) =
        ControlSettings(name = "k", minValue = min, maxValue = max, sysex = sysex)

    private val editorMode = "F0 52 00 66 50 F7"
    private val param = "F0 52 00 66 31 00 00 vl vh F7"

    @Test fun preludeComesFirstThenTheKnobValuesInOrder() {
        val knobs = listOf(knob(""), knob(param, 0, 1), knob("F0 7E vv F7"))
        val msgs = ControlResend.messages(editorMode, knobs, listOf(5, 1, 64)).map(::hex)
        assertEquals(listOf("F0 52 00 66 50 F7", "F0 52 00 66 31 00 00 01 00 F7", "F0 7E 40 F7"), msgs)
    }

    @Test fun noPreludeMeansOnlyTheKnobMessages() {
        val msgs = ControlResend.messages("", listOf(knob(param, 0, 1)), listOf(0))
        assertEquals(1, msgs.size)
    }

    @Test fun preludeIsNotSentWhenNoKnobHasASysex() {
        assertTrue(ControlResend.messages(editorMode, listOf(knob(""), knob("  ")), listOf(1, 2)).isEmpty())
    }

    @Test fun invalidPreludeIsSkippedNotSentHalfBroken() {
        val msgs = ControlResend.messages("F0 52 zz F7", listOf(knob(param, 0, 1)), listOf(1))
        assertEquals(listOf("F0 52 00 66 31 00 00 01 00 F7"), msgs.map(::hex))
    }

    @Test fun knobValueIsClampedToItsRange() {
        val msgs = ControlResend.messages("", listOf(knob("F0 7E vv F7", 0, 100)), listOf(127))
        assertEquals("F0 7E 64 F7", hex(msgs.single()))
    }

    @Test fun missingKnobValuesCountAsZero() {
        val msgs = ControlResend.messages("", listOf(knob("F0 7E vv F7")), emptyList())
        assertEquals("F0 7E 00 F7", hex(msgs.single()))
    }

    @Test fun fixedSysexNeedsNoPlaceholderWhenNotRequired() {
        assertNull(SysexParser.check(editorMode, 0, requireValue = false))
        assertNotNull(SysexParser.check(editorMode, 0))                  // as a knob template it still needs one
        assertNotNull(SysexParser.check("50 F7", 0, requireValue = false)) // still must start with F0
    }
}
