package barsikbarbosik.midisquirrel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How each control type turns a CC into a state and a state into the value its SysEx carries. */
class ControlTypesTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }
    private fun control(
        type: ControlType, min: Int = 0, max: Int = 127, sysex: String = "F0 7E vv F7",
        scale: Boolean = false, flip: Boolean = false, release: Boolean = false,
        options: List<SelectOption> = emptyList()
    ) = ControlSettings(
        name = "c", minValue = min, maxValue = max, sysex = sysex, scale = scale, type = type,
        flipOnPress = flip, sendOnRelease = release, options = options
    )

    private val opts = listOf(SelectOption("Clean", 0), SelectOption("Crunch", 5), SelectOption("Lead", 9))

    // ---- knob / slider ----

    @Test fun sliderBehavesLikeAKnob() {
        val s = control(ControlType.SLIDER, max = 30, scale = true)
        assertEquals(15, ControlMapping.stateFromCc(s, 64, 0))
        assertEquals(30, ControlMapping.sentValue(s, 100)) // clamped
    }

    @Test fun knobCcIsClampedIntoItsState() =
        assertEquals(30, ControlMapping.stateFromCc(control(ControlType.KNOB, max = 30), 100, 0))

    // ---- toggle ----

    @Test fun toggleFollowsTheCcByDefault() {
        val t = control(ControlType.TOGGLE)
        assertEquals(1, ControlMapping.stateFromCc(t, 64, 0))
        assertEquals(1, ControlMapping.stateFromCc(t, 127, 1))
        assertEquals(0, ControlMapping.stateFromCc(t, 63, 1))
        assertEquals(0, ControlMapping.stateFromCc(t, 0, 0))
    }

    @Test fun flipOnPressToggleFlipsOnPressAndIgnoresRelease() {
        val t = control(ControlType.TOGGLE, flip = true)
        assertEquals(1, ControlMapping.stateFromCc(t, 127, 0))
        assertEquals(0, ControlMapping.stateFromCc(t, 127, 1))
        assertNull(ControlMapping.stateFromCc(t, 0, 1)) // the footswitch's release: no change
    }

    @Test fun toggleSendsItsOffAndOnValues() {
        val t = control(ControlType.TOGGLE, min = 0, max = 1)
        assertEquals(0, ControlMapping.sentValue(t, 0))
        assertEquals(1, ControlMapping.sentValue(t, 1))
        val custom = control(ControlType.TOGGLE, min = 20, max = 100)
        assertEquals(100, ControlMapping.sentValue(custom, 1))
        assertEquals(20, ControlMapping.sentValue(custom, 0))
    }

    // ---- button ----

    @Test fun buttonPressesOnAnyNonZeroCc() {
        val b = control(ControlType.BUTTON)
        assertEquals(1, ControlMapping.stateFromCc(b, 1, 0))
        assertEquals(0, ControlMapping.stateFromCc(b, 0, 1))
    }

    @Test fun buttonSendsOnPressAndOnReleaseOnlyIfAsked() {
        val b = control(ControlType.BUTTON, min = 0, max = 127)
        assertTrue(ControlMapping.sendsOn(b, 1))
        assertFalse(ControlMapping.sendsOn(b, 0))
        assertEquals(127, ControlMapping.sentValue(b, 1))
        val withRelease = control(ControlType.BUTTON, release = true)
        assertTrue(ControlMapping.sendsOn(withRelease, 0))
        assertEquals(0, ControlMapping.sentValue(withRelease, 0))
    }

    @Test fun otherTypesAlwaysSend() {
        assertTrue(ControlMapping.sendsOn(control(ControlType.TOGGLE), 0))
        assertTrue(ControlMapping.sendsOn(control(ControlType.KNOB), 0))
    }

    @Test fun buttonMaySendAFixedMessage() {
        assertFalse(ControlMapping.needsValue(control(ControlType.BUTTON)))
        assertTrue(ControlMapping.needsValue(control(ControlType.SELECT)))
    }

    // ---- select box / list ----

    @Test fun selectSendsTheChosenOptionsValue() {
        val s = control(ControlType.SELECT, options = opts)
        assertEquals(5, ControlMapping.sentValue(s, 1))
        assertNull(ControlMapping.sentValue(s, 7)) // no such option: nothing sent
    }

    @Test fun selectPicksTheOptionWithTheCcValue() {
        val s = control(ControlType.LIST, options = opts)
        assertEquals(2, ControlMapping.stateFromCc(s, 9, 0))
        assertNull(ControlMapping.stateFromCc(s, 6, 0)) // matches no option
    }

    @Test fun scaledSelectSpreadsTheCcOverTheOptions() {
        val s = control(ControlType.SELECT, scale = true, options = opts)
        assertEquals(0, ControlMapping.stateFromCc(s, 0, 0))
        assertEquals(0, ControlMapping.stateFromCc(s, 42, 0))
        assertEquals(1, ControlMapping.stateFromCc(s, 43, 0))
        assertEquals(1, ControlMapping.stateFromCc(s, 85, 0))
        assertEquals(2, ControlMapping.stateFromCc(s, 86, 0))
        assertEquals(2, ControlMapping.stateFromCc(s, 127, 0))
    }

    @Test fun selectWithoutOptionsIgnoresCcs() =
        assertNull(ControlMapping.stateFromCc(control(ControlType.SELECT, scale = true), 64, 0))

    @Test fun maxSentOfASelectIsItsLargestOptionValue() {
        assertEquals(9, ControlMapping.maxSent(control(ControlType.SELECT, options = opts)))
        assertEquals(127, ControlMapping.maxSent(control(ControlType.KNOB, min = 127, max = 0)))
    }

    // ---- settings changes ----

    @Test fun knobValueSurvivesTurningIntoASlider() {
        val k = control(ControlType.KNOB, max = 100)
        assertEquals(80, ControlMapping.carryState(k, k.copy(type = ControlType.SLIDER), 80))
        assertEquals(50, ControlMapping.carryState(k, k.copy(maxValue = 50), 80)) // narrower range: clamped
    }

    @Test fun anotherTypeStartsOverAtZero() {
        val k = control(ControlType.KNOB)
        assertEquals(0, ControlMapping.carryState(k, k.copy(type = ControlType.TOGGLE), 80))
        assertEquals(0, ControlMapping.carryState(k, k.copy(type = ControlType.SELECT, options = opts), 1))
    }

    @Test fun fewerOptionsKeepTheIndexInRange() {
        val s = control(ControlType.SELECT, options = opts)
        assertEquals(1, ControlMapping.carryState(s, s.copy(options = opts.take(2)), 2))
    }

    // ---- resend ----

    @Test fun resendSendsStatesButSkipsButtons() {
        val controls = listOf(
            control(ControlType.TOGGLE, min = 0, max = 1),
            control(ControlType.BUTTON),
            control(ControlType.SELECT, options = opts)
        )
        val msgs = ControlResend.messages("", controls, listOf(1, 1, 2)).map(::hex)
        assertEquals(listOf("F0 7E 01 F7", "F0 7E 09 F7"), msgs)
    }
}
