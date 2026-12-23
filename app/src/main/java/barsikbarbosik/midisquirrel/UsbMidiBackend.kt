package barsikbarbosik.midisquirrel

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * [MidiBackend] on the USB host API, for Android 5, which has no MIDI service. USB devices only (no Bluetooth,
 * no virtual ports). A device is listed once the user has allowed access to it and it turns out to be MIDI.
 */
class UsbMidiBackend(private val context: Context, private val handler: Handler) : MidiBackend {
    private val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager

    private class Found(val usb: UsbDevice, val device: BridgeDevice)

    private val reported = HashSet<Int>() // device ids the engine knows about (handler thread only)

    // by UsbDevice.deviceId; null = probed and not a MIDI device. Guarded by `this` (the engine starts on main).
    private val probed = HashMap<Int, Found?>()

    // permission dialogs, one at a time (handler thread only)
    private val toAsk = ArrayDeque<UsbDevice>()
    private var asking: UsbDevice? = null

    private var onAdded: (BridgeDevice) -> Unit = {}
    private var onRemoved: (BridgeDevice) -> Unit = {}

    @Synchronized
    override fun devices(): List<BridgeDevice> =
        usb.deviceList.values.mapNotNull { probe(it)?.device }.sortedBy { it.id }

    override fun watch(onAdded: (BridgeDevice) -> Unit, onRemoved: (BridgeDevice) -> Unit) {
        this.onAdded = onAdded
        this.onRemoved = onRemoved
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(ACTION_PERMISSION)
        }
        context.registerReceiver(receiver, filter, null, handler)
        handler.post { reported += devices().map { it.id } }
        // For devices that were plugged in before the app started. Not at once: at boot the system may still be
        // about to grant the access the user made the default
        handler.postDelayed({
            rescan()
            usb.deviceList.values.forEach { ask(it) }
        }, ASK_DELAY_MS)
    }

    override fun rescan() {
        usb.deviceList.values.forEach { if (usb.hasPermission(it)) added(it) }
    }

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION") // the typed getParcelableExtra is API 33
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            when (intent.action) {
                // no asking here: the system shows its own prompt for a new device (see the android5 manifest)
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> device?.let { if (usb.hasPermission(it)) added(it) }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> device?.let { removed(it) }
                ACTION_PERMISSION -> {
                    val answered = asking
                    asking = null
                    // a refusal is remembered until the device is plugged in again
                    if (answered != null && usb.hasPermission(answered)) added(answered)
                    askNext()
                }
            }
        }
    }

    private fun added(device: UsbDevice) {
        val found = synchronized(this) { probe(device) } ?: return
        if (reported.add(found.device.id)) onAdded(found.device)
    }

    private fun removed(device: UsbDevice) {
        toAsk.removeAll { it.deviceId == device.deviceId }
        if (asking?.deviceId == device.deviceId) {
            asking = null
            askNext()
        }
        reported -= device.deviceId
        val found = synchronized(this) { probed.remove(device.deviceId) } ?: return
        onRemoved(found.device)
    }

    private fun ask(device: UsbDevice) {
        if (!mayBeMidi(device) || usb.hasPermission(device)) return
        toAsk.addLast(device)
        askNext()
    }

    private fun askNext() {
        if (asking != null) return
        val device = toAsk.removeFirstOrNull() ?: return
        asking = device
        val answer = Intent(ACTION_PERMISSION).setPackage(context.packageName)
        // mutable: the system adds its answer to the intent (the flag exists, and is required, from Android 12)
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        usb.requestPermission(device, PendingIntent.getBroadcast(context, 0, answer, flags))
    }

    /** An empty interface list says nothing (see [UsbMidiDescriptors.find]): such a device has to be opened. */
    private fun mayBeMidi(device: UsbDevice): Boolean =
        device.interfaceCount == 0 || (0 until device.interfaceCount).any {
            val i = device.getInterface(it)
            i.interfaceClass == UsbConstants.USB_CLASS_AUDIO && i.interfaceSubclass == MIDI_STREAMING
        }

    private fun probe(device: UsbDevice): Found? {
        if (probed.containsKey(device.deviceId)) return probed[device.deviceId]
        if (!mayBeMidi(device) || !usb.hasPermission(device)) return null
        val connection = usb.openDevice(device) ?: return null // not cached: try again later
        val midi = try {
            UsbMidiDescriptors.find(connection.rawDescriptors)
        } finally {
            connection.close()
        }
        // the same "manufacturer product" name Android 6+ gives it, so saved configs and filters carry over
        val name = listOfNotNull(device.manufacturerName, device.productName).joinToString(" ").trim()
            .ifEmpty { "MIDI device ${device.deviceId}" }
        val found = midi?.let { Found(device, BridgeDevice(device.deviceId, name, isHardware = true)) }
        probed[device.deviceId] = found
        return found
    }

    override fun open(device: BridgeDevice, onOpened: (MidiLink?) -> Unit) {
        val link = link(device.id)
        handler.post { onOpened(link) } // answers later, as Android's MIDI service does
    }

    private fun link(id: Int): Link? {
        val device = synchronized(this) { probed[id] }?.usb ?: return null
        val connection = usb.openDevice(device) ?: return null
        var link: Link? = null
        try {
            val midi = UsbMidiDescriptors.find(connection.rawDescriptors) ?: return null
            // null when Android lists no interfaces for the device: then it has to be built
            val listed = (0 until device.interfaceCount).map { device.getInterface(it) }.firstOrNull { it.id == midi.id }
            val usbInterface = listed ?: buildInterface(midi)
            if (connection.claimInterface(usbInterface, true)) { // true: take it from the kernel's driver
                link = Link(connection, usbInterface, midi, endpointOf(listed, midi.input), endpointOf(listed, midi.output))
            }
            return link
        } finally {
            if (link == null) connection.close()
        }
    }

    // The constructors are hidden but public, and Android 5 doesn't restrict them
    private fun buildInterface(midi: UsbMidiInterface): UsbInterface =
        UsbInterface::class.java
            .getConstructor(INT, INT, String::class.java, INT, INT, INT)
            .newInstance(midi.id, midi.alternateSetting, null, UsbConstants.USB_CLASS_AUDIO, MIDI_STREAMING, 0)

    /** A built interface must not be asked for its endpoints (it has no list at all: NullPointerException). */
    private fun endpointOf(listed: UsbInterface?, info: UsbEndpointInfo?): UsbEndpoint? {
        if (info == null) return null
        return listed?.let { i -> (0 until i.endpointCount).map { i.getEndpoint(it) }.firstOrNull { it.address == info.address } }
            ?: UsbEndpoint::class.java
                .getConstructor(INT, INT, INT, INT)
                .newInstance(info.address, info.attributes, info.maxPacketSize, info.interval)
    }

    /** Reading and writing each have their own thread, so a slow device can't hold up the MIDI thread. */
    private inner class Link(
        private val connection: UsbDeviceConnection,
        private val usbInterface: UsbInterface,
        private val midi: UsbMidiInterface,
        private val input: UsbEndpoint?,
        private val output: UsbEndpoint?
    ) : MidiLink {
        private val queue = LinkedBlockingQueue<ByteArray>(QUEUE_SIZE)
        private var reader: Thread? = null
        private var writer: Thread? = null

        @Volatile
        private var open = true

        override val canSend get() = output != null

        override fun start(onBytes: (ByteArray, Int, Int, Long) -> Unit) {
            input?.let { endpoint -> reader = thread("usb-midi-in") { read(endpoint, onBytes) } }
            output?.let { endpoint -> writer = thread("usb-midi-out") { write(endpoint) } }
        }

        private fun thread(name: String, body: () -> Unit) = Thread {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            body()
        }.also { it.name = name; it.start() }

        private fun read(endpoint: UsbEndpoint, onBytes: (ByteArray, Int, Int, Long) -> Unit) {
            val buffer = ByteArray(endpoint.maxPacketSize.coerceAtLeast(4))
            val cables = midi.input?.cables ?: 1
            while (open) {
                val started = SystemClock.uptimeMillis()
                val n = connection.bulkTransfer(endpoint, buffer, buffer.size, READ_TIMEOUT_MS)
                if (n > 0) {
                    val bytes = UsbMidiPackets.decode(buffer, n, cables)
                    if (bytes.isNotEmpty()) onBytes(bytes, 0, bytes.size, System.nanoTime())
                } else if (n < 0 && SystemClock.uptimeMillis() - started < READ_TIMEOUT_MS / 2) {
                    SystemClock.sleep(READ_TIMEOUT_MS.toLong()) // failed at once (unplugged): don't spin
                }
            }
        }

        private fun write(endpoint: UsbEndpoint) {
            // after close() the queue is still emptied: the note-offs of a stopping session are in it
            while (open || queue.isNotEmpty()) {
                val packets = queue.poll(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS) ?: continue
                var at = 0
                while (at < packets.size) {
                    val chunk = packets.copyOfRange(at, minOf(packets.size, at + endpoint.maxPacketSize))
                    if (connection.bulkTransfer(endpoint, chunk, chunk.size, WRITE_TIMEOUT_MS) != chunk.size) {
                        Log.w(TAG, "USB write failed, message dropped")
                        if (!open) queue.clear() // gone: don't keep close() waiting
                        break
                    }
                    at += chunk.size
                }
            }
        }

        /** [timestamp] is ignored: messages go out in order, as soon as the device takes them. */
        override fun send(msg: ByteArray, timestamp: Long) {
            if (!open || output == null) return
            if (!queue.offer(UsbMidiPackets.encode(msg))) throw IOException("The device isn't taking MIDI")
        }

        override fun close() {
            open = false
            // both threads must be out of the connection before it is closed
            writer?.join(CLOSE_WAIT_MS)
            reader?.join(CLOSE_WAIT_MS)
            connection.releaseInterface(usbInterface)
            connection.close()
        }
    }

    private companion object {
        const val TAG = "UsbMidi"
        const val ACTION_PERMISSION = "barsikbarbosik.midisquirrel.USB_PERMISSION"
        const val MIDI_STREAMING = 3
        const val ASK_DELAY_MS = 3000L
        const val READ_TIMEOUT_MS = 100 // how long close() may wait for the reader
        const val WRITE_TIMEOUT_MS = 200
        const val CLOSE_WAIT_MS = 500L
        const val QUEUE_SIZE = 1024
        val INT: Class<Int> = Int::class.javaPrimitiveType!!
    }
}
