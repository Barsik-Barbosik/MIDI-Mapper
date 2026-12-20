package barsikbarbosik.midimapper

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class BridgeState { IDLE, WAITING, CONNECTING, CONNECTED }

/** What the bridge is doing, for the home status card and the service notification. */
data class BridgeStatus(
    val state: BridgeState = BridgeState.IDLE,
    val headline: String = "Not connected",
    val detail: String? = null,
    val problem: Boolean = false, // detail is an error
    val active: Boolean = false   // a bridge session is running (Disconnect stops it), even while waiting for devices
)

/** Message counters per direction (source → target, target → source); the UI blinks on every change. */
data class MidiTraffic(val forward: Long = 0, val reverse: Long = 0)

/**
 * Process-wide MIDI engine (kept under the old ViewModel name so the UI code is unchanged).
 * It is a singleton, not an androidx ViewModel, so it outlives the Activity: [MidiService] keeps the
 * process alive and the connection stays up with the screen off or the app closed.
 *
 * Source and target are device names; null means "any connected device" (USB / Bluetooth hardware).
 * A bridge session opens every device that matches a role and keeps following plug/unplug until Disconnect:
 * - source X → target Y: the classic pair,
 * - any → Y / X → any: every other device feeds Y / X feeds every other device,
 * - any → any: a hub, every device feeds every other device.
 *
 * Threading: everything that touches the session (routing, device callbacks, opening, timers) runs on one
 * dedicated high-priority MIDI thread, never on the UI thread, so a busy screen can't delay a note. The UI
 * only reads StateFlows; the per-message log and counters are published to it at most [UI_FLUSH_MS] apart.
 */
class MidiViewModel private constructor(private val context: Context) {
    companion object {
        @Volatile
        private var instance: MidiViewModel? = null

        fun get(context: Context): MidiViewModel =
            instance ?: synchronized(this) {
                instance ?: MidiViewModel(context.applicationContext).also { instance = it }
            }

        /** UI label of the null pick. */
        const val ANY_DEVICE = "Any connected device"

        private const val PREFS = "midimapper_prefs"
        private const val PREF_AUTO_CONNECT = "auto_connect"
        private const val PREF_REVERSE = "reverse_routing"
        private const val PREF_CONFIG = "last_config_file"
        private const val PREF_OPEN_AT_BOOT = "open_at_boot" // read by BootReceiver
        private const val PREF_FILTERS = "device_filters"   // JSON: stable device name -> DeviceFilter
        private const val MAX_AUTO_ATTEMPTS = 10
        private const val SETTLE_MS = 500L     // ignore what a device sends right after it was opened
        private const val ECHO_WINDOW_MS = 50L // a copy of what we just sent to a device, coming back from it, is an echo
        private const val ECHO_HISTORY = 32
        private const val UI_FLUSH_MS = 100L    // log + traffic counters reach the UI at most 10 times a second
        private const val LOG_LINES = 5
    }

    // The MIDI thread. AUDIO priority: may preempt the UI, like an audio app's mixer thread.
    private val midiThread = HandlerThread("MidiMapper-midi", Process.THREAD_PRIORITY_AUDIO).apply { start() }
    private val midiHandler = Handler(midiThread.looper)
    // immediate: launched from the MIDI thread it runs inline, from elsewhere it is posted to the MIDI thread
    private val scope = CoroutineScope(SupervisorJob() + midiHandler.asCoroutineDispatcher("midi").immediate)

    /** Runs [block] on the MIDI thread (inline if already there). Public entry points that touch the session use it. */
    private fun onMidiThread(block: () -> Unit) {
        if (Looper.myLooper() == midiThread.looper) block() else midiHandler.post(block)
    }
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val midiManager = context.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    // not SCREEN_DIM: the screen may stay off (headless); only the CPU must stay awake
    private val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MidiMapper::MidiWakeLock")

    private val _autoConnect = MutableStateFlow(prefs.getBoolean(PREF_AUTO_CONNECT, false))
    val autoConnect: StateFlow<Boolean> = _autoConnect.asStateFlow()

    /** True after the user pressed Disconnect: autoconnect stays quiet until they connect again or toggle it. */
    private var userDisconnected = false
    private var autoJob: Job? = null
    private var syncJob: Job? = null
    private var autoAttempts = 0

    private val _devices = MutableStateFlow<List<MidiDeviceInfo>>(emptyList())
    val devices: StateFlow<List<MidiDeviceInfo>> = _devices.asStateFlow()

    private val _selectedSourceName = MutableStateFlow<String?>(null) // null = any connected device
    val selectedSourceName: StateFlow<String?> = _selectedSourceName.asStateFlow()

    private val _selectedTargetName = MutableStateFlow<String?>(null) // null = any connected device
    val selectedTargetName: StateFlow<String?> = _selectedTargetName.asStateFlow()

    private val _midiConfig = MutableStateFlow(MidiConfig())
    val midiConfig: StateFlow<MidiConfig> = _midiConfig.asStateFlow()

    private val _learningKnobIndex = MutableStateFlow<Pair<Int, Int>?>(null)
    /** (pageIndex, knobIndex) waiting for a CC from a controller, or null. */
    val learningKnob: StateFlow<Pair<Int, Int>?> = _learningKnobIndex.asStateFlow()

    private val _learnedCc = MutableStateFlow<Int?>(null)
    val learnedCc: StateFlow<Int?> = _learnedCc.asStateFlow()

    private val _knobValues = MutableStateFlow(emptyList<Int>())
    val knobValues: StateFlow<List<Int>> = _knobValues.asStateFlow()

    private val _bridgeStatus = MutableStateFlow(BridgeStatus())
    val bridgeStatus: StateFlow<BridgeStatus> = _bridgeStatus.asStateFlow()

    private val _traffic = MutableStateFlow(MidiTraffic())
    val traffic: StateFlow<MidiTraffic> = _traffic.asStateFlow()

    private val _receivedMidiMessages = MutableStateFlow<List<String>>(emptyList())
    val receivedMidiMessages: StateFlow<List<String>> = _receivedMidiMessages.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _reverseRouting = MutableStateFlow(prefs.getBoolean(PREF_REVERSE, false))
    val reverseRouting: StateFlow<Boolean> = _reverseRouting.asStateFlow()

    // ---- per-device filters (global, not per config) ----

    private val _deviceFilters = MutableStateFlow(loadFilters())
    /** Stable device name → filter; devices without an entry pass everything. */
    val deviceFilters: StateFlow<Map<String, DeviceFilter>> = _deviceFilters.asStateFlow()

    private fun loadFilters(): Map<String, DeviceFilter> = try {
        prefs.getString(PREF_FILTERS, null)?.let { Json.decodeFromString<Map<String, DeviceFilter>>(it) } ?: emptyMap()
    } catch (e: Exception) {
        e.printStackTrace()
        emptyMap()
    }

    fun filterFor(name: String): DeviceFilter = _deviceFilters.value[stableName(name)] ?: DeviceFilter()

    /** Changes a device's filter (by name as listed); applies to the running session at once. */
    fun setDeviceFilter(name: String, filter: DeviceFilter) {
        val key = stableName(name)
        _deviceFilters.update { if (filter.isDefault) it - key else it + (key to filter) }
        prefs.edit().putString(PREF_FILTERS, Json.encodeToString(_deviceFilters.value)).apply()
        onMidiThread {
            for (ep in endpoints.values) ep.filter = filterFor(ep.name)
            refreshStatus()
        }
    }

    // ---- bridge session (MIDI thread only) ----

    /** One opened MIDI device taking part in the bridge. */
    private class Endpoint(val info: MidiDeviceInfo, val device: MidiDevice, val name: String) {
        val id get() = info.id
        var output: MidiOutputPort? = null // the device's MIDI out: we listen to it
        var input: MidiInputPort? = null   // the device's MIDI in: we send to it
        val readyAt = SystemClock.uptimeMillis() + SETTLE_MS
        val recentlySent = ArrayDeque<Pair<Long, ByteArray>>() // echo guard
        var filter = DeviceFilter() // cached from deviceFilters (MIDI thread reads it per message)

        fun close() {
            output?.close()
            input?.close()
            device.close() // also releases the USB connection
        }
    }

    private val endpoints = LinkedHashMap<Int, Endpoint>() // by MidiDeviceInfo id

    /**
     * Notes (and sustain pedals) that are down on a receiver because a sender pressed them: sender id →
     * packed (receiver id, channel, note; note 128 = sustain). If the sender goes away mid-note, the receiver
     * would hold the note forever; [releaseHeld] sends the matching note-offs.
     */
    private val held = HashMap<Int, HashSet<Long>>()
    private val opening = HashSet<Int>()
    private var sessionActive = false
    private var session = 0 // bumped on start/stop: late open callbacks of an old session are discarded
    private var sessionSource: String? = null // the picks the running session was started with (null = any)
    private var sessionTarget: String? = null

    private val isHub get() = sessionSource == null && sessionTarget == null

    private fun deviceName(info: MidiDeviceInfo): String =
        info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${info.id}"

    /** "Any" means real hardware: never virtual ports published by other apps. */
    private fun isHardware(info: MidiDeviceInfo) =
        info.type == MidiDeviceInfo.TYPE_USB || info.type == MidiDeviceInfo.TYPE_BLUETOOTH

    private fun matches(info: MidiDeviceInfo, pick: String?) =
        if (pick == null) isHardware(info) else stableName(info) == stableName(pick)

    // With one side "any", the device picked for the other side is left out of it: it would feed itself.
    private fun isSource(info: MidiDeviceInfo) = matches(info, sessionSource) &&
        !(sessionSource == null && sessionTarget != null && matches(info, sessionTarget))

    private fun isTarget(info: MidiDeviceInfo) = matches(info, sessionTarget) &&
        !(sessionTarget == null && sessionSource != null && matches(info, sessionSource))

    private fun receiverFor(id: Int) = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            val bytes = msg.copyOfRange(offset, offset + count)
            midiHandler.post { onMidi(id, bytes, timestamp) } // MIDI thread, in arrival order
        }
    }

    private fun onMidi(fromId: Int, bytes: ByteArray, timestamp: Long) {
        val from = endpoints[fromId] ?: return
        if (bytes.isEmpty() || SystemClock.uptimeMillis() < from.readyAt || isEcho(from, bytes)) return
        if (!from.filter.passes(bytes)) return // per-device filter: this device may not send this kind of message
        when {
            isSource(from.info) -> fromSource(from, bytes, timestamp)
            isTarget(from.info) && _reverseRouting.value -> fromTarget(from, bytes, timestamp)
        }
    }

    /** Source → targets, through the knob mapping (MIDI learn, CC → SysEx). */
    private fun fromSource(from: Endpoint, msg: ByteArray, timestamp: Long) {
        forwardCount++
        log(if (sessionSource == null) "${label(from.name)}: " else "", msg)
        // with "any" targets the sender is one of them: never send its own messages back to it
        val exclude = if (sessionTarget == null) from.id else -1

        val learning = _learningKnobIndex.value
        if (learning != null) {
            val (pageIndex, knobIndex) = learning
            if (msg.size >= 2 && msg[0].toInt() and 0xF0 == 0xB0) { // Control Change
                val cc = msg[1].toInt()
                _learnedCc.value = cc
                val current = _midiConfig.value.pages[pageIndex].knobSettings[knobIndex]
                updateKnobSetting(pageIndex, knobIndex, current.copy(cc = cc))
                _learningKnobIndex.value = null
            }
            return
        }

        if (msg.size >= 3 && msg[0].toInt() and 0xF0 == 0xB0) { // Control Change: mapped to a knob?
            val cc = msg[1].toInt()
            val value = msg[2].toInt()
            var globalKnobIndex = 0
            for (page in _midiConfig.value.pages) {
                for (knob in page.knobSettings) {
                    if (knob.cc == cc) {
                        // scale: the controller's whole 0..127 travel covers min..max (else values are clamped)
                        val knobValue = if (knob.scale && knob.maxValue != knob.minValue) {
                            knob.minValue + Math.round(value * (knob.maxValue - knob.minValue) / 127f)
                        } else value
                        setKnob(globalKnobIndex, knobValue, exclude) // updates the knob, sends its SysEx if any
                        if (knob.sysex.isNotBlank()) return       // replaced by the SysEx: don't forward the CC
                        sendToTargets(msg, timestamp, exclude, from.id)
                        return
                    }
                    globalKnobIndex++
                }
            }
        }
        sendToTargets(msg, timestamp, exclude, from.id) // everything else passes through unchanged
    }

    /** Target → sources: plain pass-through, only when reverse routing is on. */
    private fun fromTarget(from: Endpoint, msg: ByteArray, timestamp: Long) {
        reverseCount++
        log("\u2190 ${label(from.name)}: ", msg)
        val exclude = if (sessionSource == null) from.id else -1
        for (ep in endpoints.values) if (isSource(ep.info) && ep.id != exclude) send(ep, msg, timestamp, from.id)
    }

    /** [fromId]: the device the message came from (-1: generated here, e.g. a knob's SysEx). */
    private fun sendToTargets(msg: ByteArray, timestamp: Long, exclude: Int, fromId: Int = -1) {
        for (ep in endpoints.values) if (isTarget(ep.info) && ep.id != exclude) send(ep, msg, timestamp, fromId)
    }

    /** [force]: ignore the receive filter (panic, note-off releases: never leave a note hanging). */
    private fun send(ep: Endpoint, msg: ByteArray, timestamp: Long, fromId: Int = -1, force: Boolean = false) {
        val input = ep.input ?: return
        if (!force && !ep.filter.receive) return
        ep.recentlySent.addLast(SystemClock.uptimeMillis() to msg)
        if (ep.recentlySent.size > ECHO_HISTORY) ep.recentlySent.removeFirst()
        if (fromId >= 0) trackHeld(fromId, ep.id, msg)
        try {
            if (timestamp > 0) input.send(msg, 0, msg.size, timestamp) else input.send(msg, 0, msg.size)
        } catch (e: java.io.IOException) {
            e.printStackTrace()
        }
    }

    private fun heldKey(receiverId: Int, channel: Int, note: Int) =
        (receiverId.toLong() shl 16) or (channel.toLong() shl 8) or note.toLong()

    /** Remembers note-ons and sustain-downs passed from [fromId] to [toId]; forgets them on the matching release. */
    private fun trackHeld(fromId: Int, toId: Int, msg: ByteArray) {
        if (msg.size < 3) return
        val status = msg[0].toInt() and 0xFF
        val channel = status and 0x0F
        val data1 = msg[1].toInt()
        val data2 = msg[2].toInt()
        when (status and 0xF0) {
            0x90 -> if (data2 > 0) {
                held.getOrPut(fromId) { HashSet() } += heldKey(toId, channel, data1)
            } else held[fromId]?.remove(heldKey(toId, channel, data1))
            0x80 -> held[fromId]?.remove(heldKey(toId, channel, data1))
            0xB0 -> if (data1 == 64) { // sustain pedal
                if (data2 >= 64) held.getOrPut(fromId) { HashSet() } += heldKey(toId, channel, 128)
                else held[fromId]?.remove(heldKey(toId, channel, 128))
            }
        }
    }

    /** Releases on every receiver what [fromId] left pressed (it was unplugged, or the session ends). */
    private fun releaseHeld(fromId: Int) {
        val keys = held.remove(fromId) ?: return
        for (key in keys) {
            val ep = endpoints[(key shr 16).toInt()] ?: continue
            val channel = ((key shr 8) and 0xFF).toInt()
            val note = (key and 0xFF).toInt()
            val off = if (note == 128) byteArrayOf((0xB0 or channel).toByte(), 64, 0)
            else byteArrayOf((0x80 or channel).toByte(), note.toByte(), 0)
            send(ep, off, 0, force = true)
        }
    }

    /** A device is gone: release what it held on others, and forget what others held on it. */
    private fun forgetEndpoint(id: Int) {
        releaseHeld(id)
        held.values.forEach { set -> set.removeAll { (it shr 16).toInt() == id } }
    }

    /**
     * Panic: sustain off, All Sound Off and All Notes Off on all 16 channels of every connected device
     * (sources too: a keyboard controller often has its own sounds).
     */
    private val _panicSent = MutableStateFlow<Pair<Long, Int>?>(null) // (when, how many devices): UI confirmation
    val panicSent: StateFlow<Pair<Long, Int>?> = _panicSent.asStateFlow()

    fun panic() = onMidiThread {
        held.clear()
        val burst = ByteArray(16 * 9)
        for (ch in 0 until 16) {
            val st = (0xB0 or ch).toByte()
            val i = ch * 9
            burst[i] = st; burst[i + 1] = 64; burst[i + 2] = 0       // sustain off
            burst[i + 3] = st; burst[i + 4] = 120; burst[i + 5] = 0  // All Sound Off
            burst[i + 6] = st; burst[i + 7] = 123; burst[i + 8] = 0  // All Notes Off
        }
        for (ep in endpoints.values) send(ep, burst, 0, force = true)
        _panicSent.value = SystemClock.uptimeMillis() to endpoints.count { it.value.input != null }
        logLines.addLast("All notes off sent to ${endpoints.size} device(s)")
        while (logLines.size > LOG_LINES) logLines.removeFirst()
        scheduleUiFlush()
    }

    /** Devices with MIDI thru echo what they receive; in a hub that would loop forever. Drop such copies. */
    private fun isEcho(from: Endpoint, msg: ByteArray): Boolean {
        val now = SystemClock.uptimeMillis()
        while (from.recentlySent.isNotEmpty() && now - from.recentlySent.first().first > ECHO_WINDOW_MS) {
            from.recentlySent.removeFirst()
        }
        val hit = from.recentlySent.indexOfFirst { it.second.contentEquals(msg) }
        if (hit < 0) return false
        from.recentlySent.removeAt(hit)
        return true
    }

    // Per-message UI state, kept here on the MIDI thread and published in batches by [flushUi].
    private var forwardCount = 0L
    private var reverseCount = 0L
    private val logLines = ArrayDeque<String>() // formatted on flush: the hot path only stores raw bytes
    private val pendingLog = ArrayDeque<Pair<String, ByteArray>>()
    private var uiFlushPending = false
    private val flushUi = Runnable {
        uiFlushPending = false
        while (pendingLog.isNotEmpty()) {
            val (prefix, msg) = pendingLog.removeFirst()
            logLines.addLast(prefix + msg.joinToString(" ") { "%02X".format(it) })
            if (logLines.size > LOG_LINES) logLines.removeFirst()
        }
        _receivedMidiMessages.value = logLines.toList()
        _traffic.value = MidiTraffic(forwardCount, reverseCount)
    }

    private fun scheduleUiFlush() {
        if (!uiFlushPending) {
            uiFlushPending = true
            midiHandler.postDelayed(flushUi, UI_FLUSH_MS)
        }
    }

    private fun log(prefix: String, msg: ByteArray) {
        pendingLog.addLast(prefix to msg)
        if (pendingLog.size > LOG_LINES) pendingLog.removeFirst()
        scheduleUiFlush()
    }

    private val _openAtBoot = MutableStateFlow(prefs.getBoolean(PREF_OPEN_AT_BOOT, false))
    val openAtBoot: StateFlow<Boolean> = _openAtBoot.asStateFlow()

    fun setOpenAtBoot(enabled: Boolean) {
        _openAtBoot.value = enabled
        prefs.edit().putBoolean(PREF_OPEN_AT_BOOT, enabled).apply()
    }

    fun setReverseRouting(enabled: Boolean) {
        _reverseRouting.value = enabled
        prefs.edit().putBoolean(PREF_REVERSE, enabled).apply()
    }

    /** Enable/disable headless mode: bridge the saved picks at startup/boot + foreground service. */
    fun setAutoConnect(enabled: Boolean) {
        if (enabled) saveMidiConfig() // the picks to reconnect are the ones saved in the config
        _autoConnect.value = enabled
        prefs.edit().putBoolean(PREF_AUTO_CONNECT, enabled).apply()
        if (enabled) MidiService.start(context) else MidiService.stop(context)
        onMidiThread {
            if (enabled) {
                userDisconnected = false
                autoAttempts = 0
                scheduleAutoConnect()
            } else {
                autoJob?.cancel()
            }
            refreshStatus()
        }
    }

    init {
        _devices.value = midiManager.devices.toList()

        midiManager.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(device: MidiDeviceInfo) {
                _devices.value = midiManager.devices.toList()
                autoAttempts = 0
                if (sessionActive) scheduleSync() else scheduleAutoConnect()
                refreshStatus()
            }

            override fun onDeviceRemoved(device: MidiDeviceInfo) {
                _devices.value = midiManager.devices.toList()
                // only this device drops out: the session keeps running and takes it back when replugged
                forgetEndpoint(device.id) // note-offs for what it was playing on the others
                endpoints.remove(device.id)?.close()
                refreshStatus()
            }
        }, midiHandler)

        loadMidiConfig(prefs.getString(PREF_CONFIG, null) ?: "Default.json")
        onMidiThread { scheduleAutoConnect() }
    }

    /** Debounced: devices of a pair rarely show up in the same instant, and a fresh USB device needs a moment. */
    private fun scheduleAutoConnect(delayMs: Long = 700) {
        if (!_autoConnect.value) return
        autoJob?.cancel()
        autoJob = scope.launch {
            delay(delayMs)
            if (_autoConnect.value && !userDisconnected) {
                if (sessionActive) syncEndpoints() else startSession()
            }
        }
    }

    private fun scheduleSync(delayMs: Long = 700) {
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(delayMs)
            syncEndpoints()
        }
    }

    /** USB device names carry a per-plug counter ("... Series#645 MIDI 1.0"): drop it so a replugged device matches. */
    private fun stableName(info: MidiDeviceInfo): String = stableName(deviceName(info))

    private fun stableName(name: String?): String =
        (name ?: "").replace(Regex("#\\d+"), "")

    fun selectSource(name: String?) { _selectedSourceName.value = name }

    fun selectTarget(name: String?) { _selectedTargetName.value = name }

    /** Manual connect from the UI. */
    fun connect() {
        if (_autoConnect.value) saveMidiConfig() // headless mode follows the last used picks
        onMidiThread {
            userDisconnected = false
            autoAttempts = 0
            startSession()
        }
    }

    /** Manual disconnect from the UI: autoconnect stays quiet until the user connects again. */
    fun disconnect() = onMidiThread {
        userDisconnected = true
        autoJob?.cancel()
        stopSession()
    }

    private fun startSession() {
        stopSession()
        sessionSource = _selectedSourceName.value
        sessionTarget = _selectedTargetName.value
        sessionActive = true
        _connectionError.value = null
        // log and counters describe this session only
        forwardCount = 0; reverseCount = 0
        pendingLog.clear(); logLines.clear()
        _receivedMidiMessages.value = emptyList()
        _traffic.value = MidiTraffic()
        if (!wakeLock.isHeld) wakeLock.acquire()
        syncEndpoints()
    }

    private fun stopSession() {
        session++
        sessionActive = false
        syncJob?.cancel()
        held.keys.toList().forEach { releaseHeld(it) } // nothing keeps sounding after Disconnect
        endpoints.values.forEach { it.close() }
        endpoints.clear()
        opening.clear()
        if (wakeLock.isHeld) wakeLock.release()
        refreshStatus()
    }

    /** Opens every device that has a role in the session and isn't open yet; drops the ones that are gone. */
    private fun syncEndpoints() {
        if (!sessionActive) return
        val live = midiManager.devices.toList()
        _devices.value = live
        val liveIds = live.map { it.id }.toSet()
        endpoints.keys.filter { it !in liveIds }.forEach { forgetEndpoint(it); endpoints.remove(it)?.close() }
        for (info in live) {
            if (info.id in endpoints || info.id in opening) continue
            if (isSource(info) || isTarget(info)) open(info)
        }
        refreshStatus()
    }

    private fun open(info: MidiDeviceInfo) {
        opening += info.id
        val s = session
        try {
            midiManager.openDevice(info, { device ->
                opening -= info.id
                if (device == null) { openFailed(info, s); return@openDevice }
                if (s != session || !sessionActive) { device.close(); return@openDevice }
                val ep = Endpoint(info, device, deviceName(info))
                ep.filter = filterFor(ep.name)
                info.ports.firstOrNull { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }?.let { port ->
                    ep.output = device.openOutputPort(port.portNumber)
                    ep.output?.connect(MidiFramer(receiverFor(info.id)))
                }
                info.ports.firstOrNull { it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }?.let { port ->
                    ep.input = device.openInputPort(port.portNumber)
                }
                endpoints[info.id] = ep
                _connectionError.value = null
                refreshStatus()
            }, midiHandler)
        } catch (e: Exception) {
            e.printStackTrace()
            opening -= info.id
            openFailed(info, s)
        }
    }

    /** A device failed to open (busy / just replugged): try again a bit later, a limited number of times. */
    private fun openFailed(info: MidiDeviceInfo, s: Int) {
        if (s != session) return
        _connectionError.value = "Could not open ${label(deviceName(info))}"
        if (autoAttempts < MAX_AUTO_ATTEMPTS) {
            autoAttempts++
            scheduleSync(3000)
        }
        refreshStatus()
    }

    // ---- knobs and configs ----

    fun startLearning(pageIndex: Int, knobIndex: Int) {
        _learningKnobIndex.value = pageIndex to knobIndex
        _learnedCc.value = null
    }

    fun cancelLearning() {
        _learningKnobIndex.value = null
    }

    fun updateKnobSetting(pageIndex: Int, knobIndex: Int, newSettings: KnobSettings) {
        val currentConfig = _midiConfig.value
        val newPages = currentConfig.pages.toMutableList()
        val page = newPages.getOrNull(pageIndex) ?: return
        val newKnobSettings = page.knobSettings.toMutableList()

        if (knobIndex >= 0 && knobIndex < newKnobSettings.size) {
            newKnobSettings[knobIndex] = newSettings
            val newPage = page.copy(knobSettings = newKnobSettings)
            newPages[pageIndex] = newPage
            // compare-and-set: the UI (settings screen) and the MIDI thread (MIDI learn) both write it
            if (!_midiConfig.compareAndSet(currentConfig, currentConfig.copy(pages = newPages))) {
                updateKnobSetting(pageIndex, knobIndex, newSettings)
            }
        }
    }

    fun addPage() {
        val currentConfig = _midiConfig.value
        val newPage = defaultKnobPage(currentConfig.pages.size + 1)
        _midiConfig.value = currentConfig.copy(pages = currentConfig.pages + newPage)
        updateKnobValues()
    }

    /** A knob turned on screen: sends its SysEx to every target. */
    fun onKnobValueChange(knobIndex: Int, value: Int) = onMidiThread { setKnob(knobIndex, value, exclude = -1) }

    private fun setKnob(knobIndex: Int, value: Int, exclude: Int) {
        if (knobIndex >= _knobValues.value.size) return
        _knobValues.update { values -> values.toMutableList().also { if (knobIndex < it.size) it[knobIndex] = value } }
        sendKnobSysex(knobIndex, value, exclude)
    }

    private fun sendKnobSysex(knobIndex: Int, value: Int, exclude: Int) {
        var tempKnobIndex = knobIndex
        var knobSetting: KnobSettings? = null
        for (page in _midiConfig.value.pages) {
            if (tempKnobIndex < page.knobSettings.size) {
                knobSetting = page.knobSettings[tempKnobIndex]
                break
            }
            tempKnobIndex -= page.knobSettings.size
        }

        if (knobSetting == null) return
        val sysexBytes = SysexParser.build(knobSetting.sysex, // min > max is allowed (an inverted knob): coerceIn would throw on the MIDI thread
            value.coerceIn(minOf(knobSetting.minValue, knobSetting.maxValue), maxOf(knobSetting.minValue, knobSetting.maxValue)))
            ?: return
        sendToTargets(sysexBytes, 0, exclude)
    }

    fun loadMidiConfig(configName: String) {
        val loadedConfig = SettingsManager.loadSettings(context, configName)
        _midiConfig.value = loadedConfig
        prefs.edit().putString(PREF_CONFIG, configName).apply()
        // picks are names: a saved device that isn't plugged in stays picked (null = any connected device)
        _selectedSourceName.value = loadedConfig.selectedSourceDeviceName
        _selectedTargetName.value = loadedConfig.selectedTargetDeviceName
        updateKnobValues()
        refreshStatus()
    }

    private fun updateKnobValues() {
        val totalKnobs = _midiConfig.value.pages.sumOf { it.knobSettings.size }
        _knobValues.value = List(totalKnobs) { 0 }
    }

    fun getAvailableConfigs(): List<String> {
        return SettingsManager.getAvailableConfigs(context)
    }

    /** Saves the config with the current source/target picks. */
    fun saveMidiConfig() {
        val updatedConfig = _midiConfig.value.copy(
            selectedSourceDeviceName = _selectedSourceName.value,
            selectedTargetDeviceName = _selectedTargetName.value
        )
        SettingsManager.saveSettings(context, updatedConfig)
        _midiConfig.value = updatedConfig
        prefs.edit().putString(PREF_CONFIG, "${updatedConfig.configName}.json").apply() // config used by autoconnect/boot
        onMidiThread {
            autoAttempts = 0
            refreshStatus()
        }
    }

    fun updateConfigName(name: String) {
        _midiConfig.value = _midiConfig.value.copy(configName = name)
    }

    // ---- status ----

    /** Short device label: per-plug counter and the generic " MIDI 1.0" suffix dropped. */
    private fun label(name: String?): String =
        stableName(name).removeSuffix(" MIDI 1.0").trim().ifEmpty { "?" }

    /** Recomputes [bridgeStatus]. Safe from any thread: runs on the MIDI thread. */
    private fun refreshStatus() {
        scope.launch {
            val error = _connectionError.value
            if (!sessionActive) {
                _bridgeStatus.value = if (_autoConnect.value && userDisconnected) {
                    BridgeStatus(BridgeState.IDLE, "Not connected", "Auto-connect paused after Disconnect. Press Connect to resume.")
                } else {
                    BridgeStatus(BridgeState.IDLE, "Not connected", error, problem = error != null)
                }
                return@launch
            }
            val sources = endpoints.values.filter { isSource(it.info) }
            val targets = endpoints.values.filter { isTarget(it.info) }
            val routable = if (isHub) endpoints.size >= 2 else sources.isNotEmpty() && targets.isNotEmpty()
            val live = midiManager.devices
            val missing = listOfNotNull(sessionSource, sessionTarget).distinct()
                .filter { pick -> live.none { stableName(it) == stableName(pick) } }

            fun side(pick: String?, eps: List<Endpoint>) =
                pick?.let { label(it) } ?: eps.singleOrNull()?.let { label(it.name) } ?: "${eps.size} devices"

            _bridgeStatus.value = when {
                routable -> {
                    val headline = if (isHub) "Hub: ${endpoints.size} devices"
                    else "Connected: ${side(sessionSource, sources)} \u2192 ${side(sessionTarget, targets)}"
                    val devicesLine = if (sessionSource == null || sessionTarget == null) {
                        endpoints.values.joinToString(", ") { label(it.name) }
                    } else null
                    BridgeStatus(
                        BridgeState.CONNECTED, headline,
                        error ?: devicesLine?.let { "Devices: $it" }, problem = error != null, active = true
                    )
                }
                error != null && autoAttempts >= MAX_AUTO_ATTEMPTS -> BridgeStatus(
                    BridgeState.WAITING, "Gave up opening a device",
                    "$error after $MAX_AUTO_ATTEMPTS tries. Replug it or press Disconnect and Connect.",
                    problem = true, active = true
                )
                missing.isNotEmpty() -> BridgeStatus(
                    BridgeState.WAITING, "Waiting for ${missing.joinToString(" and ") { label(it) }}\u2026",
                    error, problem = error != null, active = true
                )
                opening.isNotEmpty() -> BridgeStatus(BridgeState.CONNECTING, "Connecting\u2026", active = true)
                error != null -> BridgeStatus(
                    BridgeState.WAITING, "Retrying $autoAttempts/$MAX_AUTO_ATTEMPTS\u2026", error,
                    problem = true, active = true
                )
                isHub -> BridgeStatus(
                    BridgeState.WAITING, "Waiting for MIDI devices\u2026",
                    "The hub links every connected device with every other one: plug in at least two.", active = true
                )
                sessionSource == null -> BridgeStatus(
                    BridgeState.WAITING, "Waiting for a MIDI controller\u2026", active = true
                )
                else -> BridgeStatus(BridgeState.WAITING, "Waiting for a device to send to\u2026", active = true)
            }
        }
    }

    /** Closes the connection without touching autoconnect state (Activity finished, no service running). */
    fun shutdown() = onMidiThread { stopSession() }
}
