package barsikbarbosik.midisquirrel

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Handler
import androidx.annotation.RequiresApi

/** [MidiBackend] on Android's own MIDI service (`android.media.midi`, Android 6+). */
@RequiresApi(Build.VERSION_CODES.M)
class AndroidMidiBackend(context: Context, private val handler: Handler) : MidiBackend {
    private val midiManager = context.getSystemService(Context.MIDI_SERVICE) as MidiManager

    override fun devices(): List<BridgeDevice> = midiManager.devices.map { describe(it) }

    override fun watch(onAdded: (BridgeDevice) -> Unit, onRemoved: (BridgeDevice) -> Unit) {
        midiManager.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(device: MidiDeviceInfo) = onAdded(describe(device))
            override fun onDeviceRemoved(device: MidiDeviceInfo) = onRemoved(describe(device))
        }, handler)
    }

    override fun open(device: BridgeDevice, onOpened: (MidiLink?) -> Unit) {
        val info = midiManager.devices.firstOrNull { it.id == device.id } ?: return onOpened(null)
        midiManager.openDevice(info, { opened -> onOpened(opened?.let { Link(info, it) }) }, handler)
    }

    private fun describe(info: MidiDeviceInfo) = BridgeDevice(
        id = info.id,
        name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${info.id}",
        isHardware = info.type == MidiDeviceInfo.TYPE_USB || info.type == MidiDeviceInfo.TYPE_BLUETOOTH
    )

    private class Link(private val info: MidiDeviceInfo, private val device: MidiDevice) : MidiLink {
        private var output: MidiOutputPort? = null // the device's MIDI out
        private var input: MidiInputPort? = null   // the device's MIDI in

        override val canSend get() = input != null

        override fun start(onBytes: (ByteArray, Int, Int, Long) -> Unit) {
            port(MidiDeviceInfo.PortInfo.TYPE_OUTPUT)?.let { number ->
                output = device.openOutputPort(number)
                output?.connect(object : MidiReceiver() {
                    override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) =
                        onBytes(msg, offset, count, timestamp)
                })
            }
            port(MidiDeviceInfo.PortInfo.TYPE_INPUT)?.let { number -> input = device.openInputPort(number) }
        }

        private fun port(type: Int): Int? = info.ports.firstOrNull { it.type == type }?.portNumber

        override fun send(msg: ByteArray, timestamp: Long) {
            val port = input ?: return
            if (timestamp > 0) port.send(msg, 0, msg.size, timestamp) else port.send(msg, 0, msg.size)
        }

        override fun close() {
            output?.close()
            input?.close()
            device.close() // also releases the USB connection
        }
    }
}
