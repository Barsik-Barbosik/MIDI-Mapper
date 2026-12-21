package barsikbarbosik.midimapper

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

/** How a knob reacts to an incoming CC. */
object KnobMapping {
    /** True if a CC [cc] on MIDI channel [channel] (1..16) drives [knob]. */
    fun matches(knob: KnobSettings, cc: Int, channel: Int) =
        knob.cc == cc && (knob.channel == null || knob.channel == channel)

    /** The knob value for a CC value 0..127: scaled onto min..max if [KnobSettings.scale], else as is. */
    fun knobValue(knob: KnobSettings, ccValue: Int): Int =
        if (knob.scale && knob.maxValue != knob.minValue) {
            knob.minValue + Math.round(ccValue * (knob.maxValue - knob.minValue) / 127f)
        } else ccValue

    /** [value] limited to the knob's range; min > max is allowed (an inverted knob), unlike coerceIn. */
    fun clamp(knob: KnobSettings, value: Int): Int =
        value.coerceIn(minOf(knob.minValue, knob.maxValue), maxOf(knob.minValue, knob.maxValue))
}

object KnobResend {
    /**
     * The messages sent to a target that just connected: the current value of every knob (flat list in page
     * order, [values] by global index) that has a SysEx, preceded by [prelude] (a fixed SysEx such as a Zoom's
     * editor-mode message) if there is at least one knob message. An invalid prelude is skipped.
     */
    fun messages(prelude: String, knobs: List<KnobSettings>, values: List<Int>): List<ByteArray> {
        val knobMessages = knobs.mapIndexedNotNull { i, knob ->
            if (knob.sysex.isBlank()) null
            else SysexParser.build(knob.sysex, KnobMapping.clamp(knob, values.getOrElse(i) { 0 }))
        }
        if (knobMessages.isEmpty()) return emptyList()
        val first = if (SysexParser.check(prelude, 0, requireValue = false) == null) SysexParser.build(prelude, 0) else null
        return listOfNotNull(first) + knobMessages
    }
}
