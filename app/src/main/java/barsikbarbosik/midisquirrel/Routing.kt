package barsikbarbosik.midisquirrel

/*
 * The bridge's routing rules as plain Kotlin (no Android types), so they can be unit tested.
 * The engine (MidiViewModel) owns the devices and threads and asks these helpers what to do.
 */

/** USB device names carry a per-plug counter ("... Series#645 MIDI 1.0"): drop it so a replugged device matches. */
fun stableName(name: String?): String = (name ?: "").replace(Regex("#\\d+"), "")

/**
 * Which devices take which role in a session started with these picks (device names, null = any connected
 * hardware device). With one side "any", the device picked for the other side is left out of it: it would
 * feed itself. Any → any is a hub: every device is both.
 */
class Roles(val sourcePick: String?, val targetPick: String?) {
    val isHub get() = sourcePick == null && targetPick == null

    private fun matches(name: String, hardware: Boolean, pick: String?) =
        if (pick == null) hardware else stableName(name) == stableName(pick)

    fun isSource(name: String, hardware: Boolean) = matches(name, hardware, sourcePick) &&
        !(sourcePick == null && targetPick != null && matches(name, hardware, targetPick))

    fun isTarget(name: String, hardware: Boolean) = matches(name, hardware, targetPick) &&
        !(targetPick == null && sourcePick != null && matches(name, hardware, sourcePick))
}

/**
 * Devices with MIDI thru echo what they receive; in a hub that would loop forever. Remembers what was sent to
 * one device; an identical message coming back from it within [windowMs] is an echo (each sent copy cancels
 * one echo).
 */
class EchoGuard(private val windowMs: Long = 50, private val history: Int = 32) {
    private val sent = ArrayDeque<Pair<Long, ByteArray>>()

    fun recordSent(msg: ByteArray, now: Long) {
        sent.addLast(now to msg)
        if (sent.size > history) sent.removeFirst()
    }

    fun isEcho(msg: ByteArray, now: Long): Boolean {
        while (sent.isNotEmpty() && now - sent.first().first > windowMs) sent.removeFirst()
        val hit = sent.indexOfFirst { it.second.contentEquals(msg) }
        if (hit < 0) return false
        sent.removeAt(hit)
        return true
    }
}

/**
 * Notes and sustain pedals that are down on a receiver because a sender pressed them. If the sender goes away
 * mid-note, the receiver would hold the note forever: [release] gives the note-offs to send.
 */
class HeldNotes {
    private val held = HashMap<Int, HashSet<Long>>() // sender id → packed (receiver id, channel, note; 128 = sustain)

    private fun key(receiverId: Int, channel: Int, note: Int) =
        (receiverId.toLong() shl 16) or (channel.toLong() shl 8) or note.toLong()

    val senders: Set<Int> get() = held.keys.toSet()

    /** Remembers note-ons / sustain-downs passed from [fromId] to [toId]; forgets them on the matching release. */
    fun track(fromId: Int, toId: Int, msg: ByteArray) {
        if (msg.size < 3) return
        val status = msg[0].toInt() and 0xFF
        val channel = status and 0x0F
        val data1 = msg[1].toInt()
        val data2 = msg[2].toInt()
        when (status and 0xF0) {
            0x90 -> if (data2 > 0) add(fromId, key(toId, channel, data1)) else held[fromId]?.remove(key(toId, channel, data1))
            0x80 -> held[fromId]?.remove(key(toId, channel, data1))
            0xB0 -> if (data1 == 64) { // sustain pedal
                if (data2 >= 64) add(fromId, key(toId, channel, 128)) else held[fromId]?.remove(key(toId, channel, 128))
            }
        }
    }

    private fun add(fromId: Int, k: Long) {
        held.getOrPut(fromId) { HashSet() } += k
    }

    /** Forgets what [fromId] held and returns the (receiver id, message) pairs that release it. */
    fun release(fromId: Int): List<Pair<Int, ByteArray>> {
        val keys = held.remove(fromId) ?: return emptyList()
        return keys.map { k ->
            val receiver = (k shr 16).toInt()
            val channel = ((k shr 8) and 0xFF).toInt()
            val note = (k and 0xFF).toInt()
            receiver to if (note == 128) byteArrayOf((0xB0 or channel).toByte(), 64, 0)
            else byteArrayOf((0x80 or channel).toByte(), note.toByte(), 0)
        }
    }

    /** A receiver is gone: nothing to release on it any more. */
    fun forgetReceiver(receiverId: Int) {
        held.values.forEach { set -> set.removeAll { (it shr 16).toInt() == receiverId } }
    }

    fun clear() = held.clear()
}

/** Panic: sustain off, All Sound Off and All Notes Off on all 16 channels, as one buffer. */
fun panicBurst(): ByteArray {
    val burst = ByteArray(16 * 9)
    for (ch in 0 until 16) {
        val st = (0xB0 or ch).toByte()
        val i = ch * 9
        burst[i] = st; burst[i + 1] = 64; burst[i + 2] = 0       // sustain off
        burst[i + 3] = st; burst[i + 4] = 120; burst[i + 5] = 0  // All Sound Off
        burst[i + 6] = st; burst[i + 7] = 123; burst[i + 8] = 0  // All Notes Off
    }
    return burst
}

/**
 * How a control reacts to an incoming CC and what it sends. A control's state is an Int whose meaning depends on
 * its type (see [ControlSettings]); [sentValue] turns it into the value its SysEx carries.
 */
object ControlMapping {
    /** True if a CC [cc] on MIDI channel [channel] (1..16) drives [control]. */
    fun matches(control: ControlSettings, cc: Int, channel: Int) =
        control.cc == cc && (control.channel == null || control.channel == channel)

    /** The knob / slider value for a CC value 0..127: scaled onto min..max if [ControlSettings.scale], else as is. */
    fun knobValue(control: ControlSettings, ccValue: Int): Int =
        if (control.scale && control.maxValue != control.minValue) {
            control.minValue + Math.round(ccValue * (control.maxValue - control.minValue) / 127f)
        } else ccValue

    /**
     * The control's new state for an incoming CC value 0..127 ([current]: its state now), or null if the CC
     * leaves it as it is (a flip-on-press toggle's release, a select value that matches no option).
     */
    fun stateFromCc(control: ControlSettings, ccValue: Int, current: Int): Int? = when (control.type) {
        ControlType.KNOB, ControlType.SLIDER -> clamp(control, knobValue(control, ccValue))
        ControlType.TOGGLE ->
            if (control.flipOnPress) (if (ccValue > 0) (if (current != 0) 0 else 1) else null)
            else if (ccValue >= 64) 1 else 0
        ControlType.BUTTON -> if (ccValue > 0) 1 else 0
        ControlType.SELECT, ControlType.LIST -> {
            val n = control.options.size
            when {
                n == 0 -> null
                control.scale -> (ccValue * n / 128).coerceIn(0, n - 1)
                else -> control.options.indexOfFirst { it.value == ccValue }.takeIf { it >= 0 }
            }
        }
    }

    /** Whether changing to [state] sends the SysEx: always, except a button's release unless it asks for it. */
    fun sendsOn(control: ControlSettings, state: Int): Boolean =
        control.type != ControlType.BUTTON || state != 0 || control.sendOnRelease

    /** The value the control's SysEx carries in [state], or null if there is none (no such option). */
    fun sentValue(control: ControlSettings, state: Int): Int? = when (control.type) {
        ControlType.KNOB, ControlType.SLIDER -> clamp(control, state)
        ControlType.TOGGLE, ControlType.BUTTON -> if (state != 0) control.maxValue else control.minValue
        ControlType.SELECT, ControlType.LIST -> control.options.getOrNull(state)?.value
    }

    /** The largest value the control can send, for [SysexParser.check]. */
    fun maxSent(control: ControlSettings): Int = when (control.type) {
        ControlType.SELECT, ControlType.LIST -> control.options.maxOfOrNull { it.value } ?: 0
        else -> maxOf(control.minValue, control.maxValue)
    }

    /** A button may send a fixed message (e.g. tap tempo); every other type needs a value placeholder. */
    fun needsValue(control: ControlSettings) = control.type != ControlType.BUTTON

    /** Lowest / highest state of [control] (for the remote's arrow keys and for clamping). */
    fun stateRange(control: ControlSettings): IntRange = when (control.type) {
        ControlType.KNOB, ControlType.SLIDER ->
            minOf(control.minValue, control.maxValue)..maxOf(control.minValue, control.maxValue)
        ControlType.TOGGLE, ControlType.BUTTON -> 0..1
        ControlType.SELECT, ControlType.LIST -> 0..maxOf(0, control.options.size - 1)
    }

    /**
     * The state to keep when a control's settings change from [old] to [new]: a knob value stays for a knob or
     * slider (clamped), anything else starts over at 0 when the type changes; an option index stays in range.
     */
    fun carryState(old: ControlSettings, new: ControlSettings, state: Int): Int {
        val knobLike = setOf(ControlType.KNOB, ControlType.SLIDER)
        if (old.type != new.type && !(old.type in knobLike && new.type in knobLike)) return 0
        return if (new.type == ControlType.BUTTON) 0 else state.coerceIn(stateRange(new))
    }

    /** [value] limited to the knob's range; min > max is allowed (an inverted knob), unlike coerceIn(min, max). */
    fun clamp(control: ControlSettings, value: Int): Int =
        value.coerceIn(minOf(control.minValue, control.maxValue), maxOf(control.minValue, control.maxValue))
}

object ControlResend {
    /**
     * The messages sent to a target that just connected: the current state of every control (flat list in page
     * order, [values] by global index) that has a SysEx, preceded by [prelude] (a fixed SysEx such as a Zoom's
     * editor-mode message) if there is at least one control message. Buttons aren't resent (they are actions,
     * not states); an invalid prelude is skipped.
     */
    fun messages(prelude: String, controls: List<ControlSettings>, values: List<Int>): List<ByteArray> {
        val controlMessages = controls.mapIndexedNotNull { i, control ->
            if (control.sysex.isBlank() || control.type == ControlType.BUTTON) null
            else ControlMapping.sentValue(control, values.getOrElse(i) { 0 })?.let { SysexParser.build(control.sysex, it) }
        }
        if (controlMessages.isEmpty()) return emptyList()
        val first = if (SysexParser.check(prelude, 0, requireValue = false) == null) SysexParser.build(prelude, 0) else null
        return listOfNotNull(first) + controlMessages
    }
}
