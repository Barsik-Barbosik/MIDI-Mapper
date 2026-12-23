package barsikbarbosik.midisquirrel

/** A MIDI device as the engine and the screens see it, whatever transport found it. */
data class BridgeDevice(
    val id: Int, // unique while plugged in; changes on replug
    val name: String,
    val isHardware: Boolean // USB / Bluetooth, not a virtual port published by another app
)

/** An opened device: its MIDI out (we listen to it) and its MIDI in (we send to it). */
interface MidiLink {
    /** True if the device can be sent to; known after [start]. */
    val canSend: Boolean

    /**
     * Opens the ports. [onBytes] gets the device's raw byte stream (not framed: see [MidiFrameParser]) on a
     * transport thread; the array may be reused after the call.
     */
    fun start(onBytes: (msg: ByteArray, offset: Int, count: Int, timestamp: Long) -> Unit)

    /** Sends one or more complete messages. [timestamp] is System.nanoTime based, 0 = now. Throws IOException. */
    fun send(msg: ByteArray, timestamp: Long)

    fun close()
}

/** Where MIDI devices come from. Callbacks arrive on the thread the backend was created for (the MIDI thread). */
interface MidiBackend {
    fun devices(): List<BridgeDevice>

    fun watch(onAdded: (BridgeDevice) -> Unit, onRemoved: (BridgeDevice) -> Unit)

    /** The system may have just allowed access to a device: report any that is new. */
    fun rescan() {}

    /** [onOpened] gets null if the device can't be opened (busy, just unplugged); may also throw. */
    fun open(device: BridgeDevice, onOpened: (MidiLink?) -> Unit)
}
