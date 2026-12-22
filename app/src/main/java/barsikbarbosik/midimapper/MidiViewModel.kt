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
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
        private const val PREF_RESEND_CONTROLS = "resend_knobs"
        private const val PREF_CONTROL_VALUES = "knob_values:" // + config file name
        private const val SYSEX_GAP_MS = 20L // between the knob SysEx sent to a device that just connected
        private const val PREF_CONFIG = "last_config_file"
        private const val MAX_IMPORT_BYTES = 2 * 1024 * 1024
        private const val PREF_OPEN_AT_BOOT = "open_at_boot" // read by BootReceiver
        private const val PREF_FILTERS = "device_filters"   // JSON: stable device name -> DeviceFilter
        private const val MAX_AUTO_ATTEMPTS = 10
        private const val SETTLE_MS = 500L     // ignore what a device sends right after it was opened
        private const val ECHO_WINDOW_MS = 50L // a copy of what we just sent to a device, coming back from it, is an echo
        private const val ECHO_HISTORY = 32
        private const val UI_FLUSH_MS = 100L    // log + traffic counters reach the UI at most 10 times a second
        private const val LOG_LINES = 40 // Home's monitor shows as many as fit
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

    /** The config as last loaded or saved: the Setup screen compares it to [midiConfig] for "unsaved changes". */
    private val _savedConfig = MutableStateFlow<MidiConfig?>(null)
    val savedConfig: StateFlow<MidiConfig?> = _savedConfig.asStateFlow()
    val midiConfig: StateFlow<MidiConfig> = _midiConfig.asStateFlow()

    private val _learningControl = MutableStateFlow<Pair<Int, Int>?>(null)
    /** (pageIndex, controlIndex) waiting for a CC from a controller, or null. */
    val learningControl: StateFlow<Pair<Int, Int>?> = _learningControl.asStateFlow()

    /** Last MIDI-learned (cc, channel 1..16), for the knob settings screen. */
    private val _learnedCc = MutableStateFlow<Pair<Int, Int>?>(null)
    val learnedCc: StateFlow<Pair<Int, Int>?> = _learnedCc.asStateFlow()

    private val _controlValues = MutableStateFlow(emptyList<Int>())
    val controlValues: StateFlow<List<Int>> = _controlValues.asStateFlow()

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

    /** Send every SysEx knob's value to a target when it connects (off: knobs only send when they move). */
    private val _resendControls = MutableStateFlow(prefs.getBoolean(PREF_RESEND_CONTROLS, false))
    val resendControls: StateFlow<Boolean> = _resendControls.asStateFlow()

    fun setResendControls(enabled: Boolean) {
        _resendControls.value = enabled
        prefs.edit().putBoolean(PREF_RESEND_CONTROLS, enabled).apply()
    }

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
        val echoGuard = EchoGuard(ECHO_WINDOW_MS, ECHO_HISTORY)
        var filter = DeviceFilter() // cached from deviceFilters (MIDI thread reads it per message)

        fun close() {
            output?.close()
            input?.close()
            device.close() // also releases the USB connection
        }
    }

    private val endpoints = LinkedHashMap<Int, Endpoint>() // by MidiDeviceInfo id

    /** Notes / sustain held on receivers per sender, released when the sender leaves (see [HeldNotes]). */
    private val held = HeldNotes()
    private val opening = HashSet<Int>()
    private var sessionActive = false
    private var session = 0 // bumped on start/stop: late open callbacks of an old session are discarded
    private var roles = Roles(null, null) // the picks the running session was started with (null = any)
    private val sessionSource get() = roles.sourcePick
    private val sessionTarget get() = roles.targetPick
    private val isHub get() = roles.isHub

    private fun deviceName(info: MidiDeviceInfo): String =
        info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${info.id}"

    /** "Any" means real hardware: never virtual ports published by other apps. */
    private fun isHardware(info: MidiDeviceInfo) =
        info.type == MidiDeviceInfo.TYPE_USB || info.type == MidiDeviceInfo.TYPE_BLUETOOTH

    private fun isSource(info: MidiDeviceInfo) = roles.isSource(deviceName(info), isHardware(info))
    private fun isTarget(info: MidiDeviceInfo) = roles.isTarget(deviceName(info), isHardware(info))

    private fun receiverFor(id: Int) = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            val bytes = msg.copyOfRange(offset, offset + count)
            midiHandler.post { onMidi(id, bytes, timestamp) } // MIDI thread, in arrival order
        }
    }

    private fun onMidi(fromId: Int, bytes: ByteArray, timestamp: Long) {
        val from = endpoints[fromId] ?: return
        val now = SystemClock.uptimeMillis()
        if (bytes.isEmpty() || now < from.readyAt || from.echoGuard.isEcho(bytes, now)) return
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

        val learning = _learningControl.value
        if (learning != null) {
            val (pageIndex, controlIndex) = learning
            if (msg.size >= 2 && msg[0].toInt() and 0xF0 == 0xB0) { // Control Change
                val cc = msg[1].toInt()
                val channel = (msg[0].toInt() and 0x0F) + 1 // learn the controller's channel too
                _learnedCc.value = cc to channel
                val current = _midiConfig.value.pages[pageIndex].controls[controlIndex]
                updateControl(pageIndex, controlIndex, current.copy(cc = cc, channel = channel))
                _learningControl.value = null
            }
            return
        }

        if (msg.size >= 3 && msg[0].toInt() and 0xF0 == 0xB0) { // Control Change: mapped to a control?
            val cc = msg[1].toInt()
            val value = msg[2].toInt()
            val channel = (msg[0].toInt() and 0x0F) + 1
            var globalIndex = 0
            for (page in _midiConfig.value.pages) {
                for (control in page.controls) {
                    if (ControlMapping.matches(control, cc, channel)) {
                        // the control's new state (by its type's rules), which sends its SysEx if any
                        val current = _controlValues.value.getOrElse(globalIndex) { 0 }
                        ControlMapping.stateFromCc(control, value, current)?.let { setControl(globalIndex, it, exclude) }
                        if (control.sysex.isNotBlank()) return    // replaced by the SysEx: don't forward the CC
                        sendToTargets(msg, timestamp, exclude, from.id)
                        return
                    }
                    globalIndex++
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
        ep.echoGuard.recordSent(msg, SystemClock.uptimeMillis())
        if (fromId >= 0) held.track(fromId, ep.id, msg)
        try {
            if (timestamp > 0) input.send(msg, 0, msg.size, timestamp) else input.send(msg, 0, msg.size)
        } catch (e: java.io.IOException) {
            e.printStackTrace()
        }
    }

    /** Releases on every receiver what [fromId] left pressed (it was unplugged, or the session ends). */
    private fun releaseHeld(fromId: Int) {
        for ((receiverId, off) in held.release(fromId)) {
            endpoints[receiverId]?.let { send(it, off, 0, force = true) }
        }
    }

    /** A device is gone: release what it held on others, and forget what others held on it. */
    private fun forgetEndpoint(id: Int) {
        releaseHeld(id)
        held.forgetReceiver(id)
    }

    /**
     * Panic: sustain off, All Sound Off and All Notes Off on all 16 channels of every connected device
     * (sources too: a keyboard controller often has its own sounds).
     */
    private val _panicSent = MutableStateFlow<Pair<Long, Int>?>(null) // (when, how many devices): UI confirmation
    val panicSent: StateFlow<Pair<Long, Int>?> = _panicSent.asStateFlow()

    fun panic() = onMidiThread {
        held.clear()
        val burst = panicBurst()
        for (ep in endpoints.values) send(ep, burst, 0, force = true)
        val receivers = endpoints.count { it.value.input != null }
        _panicSent.value = SystemClock.uptimeMillis() to receivers
        logLines.addLast("Panic: all notes off sent to $receivers device${if (receivers == 1) "" else "s"}")
        while (logLines.size > LOG_LINES) logLines.removeFirst()
        scheduleUiFlush()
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

        // knob positions survive restarts: saved a second after the last change (a sweep writes once)
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        scope.launch { _controlValues.drop(1).debounce(1000).collect { saveControlValues(it) } }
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
        roles = Roles(_selectedSourceName.value, _selectedTargetName.value)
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
        held.senders.forEach { releaseHeld(it) } // nothing keeps sounding after Disconnect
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
                if (_resendControls.value && ep.input != null && isTarget(info)) {
                    // after the settle time: a device that was just plugged in may not listen yet
                    midiHandler.postDelayed({ sendControlState(ep, s) }, SETTLE_MS)
                }
            }, midiHandler)
        } catch (e: Exception) {
            e.printStackTrace()
            opening -= info.id
            openFailed(info, s)
        }
    }

    /**
     * Sends the current value of every knob that has a SysEx to [ep] (a target that just connected), spaced
     * [SYSEX_GAP_MS] apart so a slow device (the Zoom parses each one) isn't flooded.
     */
    private fun sendControlState(ep: Endpoint, s: Int) {
        val config = _midiConfig.value
        val messages = ControlResend.messages(config.resendPrelude, config.pages.flatMap { it.controls }, _controlValues.value)
        messages.forEachIndexed { i, msg ->
            midiHandler.postDelayed({
                // the device may have left, or the session ended, meanwhile
                if (s == session && endpoints[ep.id] === ep) send(ep, msg, 0)
            }, i * SYSEX_GAP_MS)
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

    // ---- controls and configs ----

    fun startLearning(pageIndex: Int, controlIndex: Int) {
        _learningControl.value = pageIndex to controlIndex
        _learnedCc.value = null
    }

    fun cancelLearning() {
        _learningControl.value = null
    }

    fun updateControl(pageIndex: Int, controlIndex: Int, newSettings: ControlSettings) {
        val currentConfig = _midiConfig.value
        val newPages = currentConfig.pages.toMutableList()
        val page = newPages.getOrNull(pageIndex) ?: return
        val newControls = page.controls.toMutableList()

        if (controlIndex >= 0 && controlIndex < newControls.size) {
            val old = newControls[controlIndex]
            newControls[controlIndex] = newSettings
            newPages[pageIndex] = page.copy(controls = newControls)
            // compare-and-set: the UI (settings screen) and the MIDI thread (MIDI learn) both write it
            if (!_midiConfig.compareAndSet(currentConfig, currentConfig.copy(pages = newPages))) {
                updateControl(pageIndex, controlIndex, newSettings)
                return
            }
            // a new type (or fewer options) may make the old state meaningless
            val global = currentConfig.pages.take(pageIndex).sumOf { it.controls.size } + controlIndex
            _controlValues.update { values ->
                if (global !in values.indices) values
                else values.toMutableList().also { it[global] = ControlMapping.carryState(old, newSettings, it[global]) }
            }
        }
    }

    // Page edits move the flat knob values along with their pages (see PageOps). They run on the MIDI thread,
    // which also reads the config and values per message, so a page never changes under a mapping lookup.
    private fun editPages(change: (PagedState) -> PagedState?) = onMidiThread {
        val next = change(PagedState(_midiConfig.value, _controlValues.value)) ?: return@onMidiThread
        _learningControl.value = null // its (page, knob) pair would point elsewhere now
        _midiConfig.value = next.config
        _controlValues.value = next.values
    }

    fun addPage() = editPages { PageOps.add(it, defaultControlPage(it.config.pages.size + 1)) }
    fun movePage(from: Int, to: Int) = editPages { PageOps.move(it, from, to) }
    fun deletePage(index: Int) = editPages { PageOps.delete(it, index) }
    fun renamePage(index: Int, name: String) = editPages { s -> PageOps.rename(s.config, index, name)?.let { s.copy(config = it) } }

    /** Deletes a saved config file; the loaded config can't be deleted (it would come back on the next save). */
    fun deleteConfig(configName: String): Boolean =
        configName != _midiConfig.value.configName && SettingsManager.deleteConfig(context, configName)

    fun configFileName(configName: String) = SettingsManager.fileNameOf(context, configName)

    /**
     * Writes the config as it is now (unsaved edits and the current device picks included) to [uri], a document
     * the user created with the system file picker (USB stick, Downloads, ...). Returns a line for the user.
     */
    suspend fun exportConfig(uri: Uri): String = withContext(Dispatchers.IO) {
        val config = _midiConfig.value.copy(
            selectedSourceDeviceName = _selectedSourceName.value,
            selectedTargetDeviceName = _selectedTargetName.value
        )
        try {
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext "Could not open the file"
            out.use { it.write(ConfigFiles.toJson(config).toByteArray()) }
            "Exported \"${config.configName}\""
        } catch (e: Exception) { // IOException, SecurityException: the stick was pulled, no permission ...
            "Export failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /**
     * Reads a config file the user picked; saves it under a name no saved config has (nothing is overwritten)
     * and loads it. Returns a line for the user.
     */
    suspend fun importConfig(uri: Uri): String {
        val parsed = withContext(Dispatchers.IO) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.use { input ->
                    // a config is a few KB: anything huge is not one (and must not run us out of memory)
                    val bytes = input.readNBytesCompat(MAX_IMPORT_BYTES + 1)
                    if (bytes.size > MAX_IMPORT_BYTES) return@withContext ConfigFiles.Parsed.Bad("The file is too big for a config")
                    String(bytes, Charsets.UTF_8)
                } ?: return@withContext ConfigFiles.Parsed.Bad("Could not open the file")
                ConfigFiles.parse(text)
            } catch (e: Exception) {
                ConfigFiles.Parsed.Bad("Could not read the file: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        return importParsed(parsed)
    }

    /** Saves a parsed config under a free name and loads it; returns a line for the user. */
    private suspend fun importParsed(parsed: ConfigFiles.Parsed): String {
        return when (parsed) {
            is ConfigFiles.Parsed.Bad -> "Import failed: ${parsed.problem}"
            is ConfigFiles.Parsed.Ok -> withContext(Dispatchers.IO) {
                val name = ConfigFiles.uniqueName(parsed.config.configName, SettingsManager.getAvailableConfigs(context))
                val config = parsed.config.copy(configName = name)
                SettingsManager.saveSettings(context, config)
                withContext(Dispatchers.Main) { loadMidiConfig(ConfigFiles.fileNameFor(name)) }
                if (name == parsed.config.configName) "Imported and loaded \"$name\""
                else "Imported as \"$name\" (a config named \"${parsed.config.configName}\" already exists) and loaded"
            }
        }
    }

    // ---- USB stick (TV boxes: the system file picker can't be used with a remote) ----

    /**
     * This app's folder on each mounted removable volume (USB stick, SD card): Android/data/<package>/files.
     * An app may write there without any permission; on a PC the files are in that folder of the stick.
     */
    private fun removableDirs(): List<java.io.File> =
        context.getExternalFilesDirs(null).filterNotNull().filter { dir ->
            try {
                android.os.Environment.isExternalStorageRemovable(dir) &&
                    android.os.Environment.getExternalStorageState(dir) == android.os.Environment.MEDIA_MOUNTED
            } catch (e: IllegalArgumentException) {
                false // not a storage volume path
            }
        }

    /** Writes the current config (as [exportConfig]) to the first USB stick; same name = replaced (a backup). */
    suspend fun exportToUsb(): String = withContext(Dispatchers.IO) {
        val dir = removableDirs().firstOrNull()
            ?: return@withContext "No USB stick found: plug one in and try again"
        val config = _midiConfig.value.copy(
            selectedSourceDeviceName = _selectedSourceName.value,
            selectedTargetDeviceName = _selectedTargetName.value
        )
        try {
            dir.mkdirs()
            val file = java.io.File(dir, ConfigFiles.fileNameFor(config.configName))
            file.writeText(ConfigFiles.toJson(config))
            "Exported to the USB stick: Android/data/${context.packageName}/files/${file.name}"
        } catch (e: Exception) {
            "Export failed: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** Config files on the USB stick(s), by file name (for the import picker). */
    suspend fun usbConfigFiles(): List<java.io.File> = withContext(Dispatchers.IO) {
        removableDirs().flatMap { dir ->
            dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json", ignoreCase = true) }.orEmpty()
        }.sortedBy { it.name.lowercase() }
    }

    suspend fun importFromUsb(file: java.io.File): String {
        val parsed = withContext(Dispatchers.IO) {
            try {
                if (file.length() > MAX_IMPORT_BYTES) ConfigFiles.Parsed.Bad("The file is too big for a config")
                else ConfigFiles.parse(file.readText())
            } catch (e: Exception) {
                ConfigFiles.Parsed.Bad("Could not read the file: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        return importParsed(parsed)
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** A control used on screen (knob turned, switch flipped, button pressed/released, option chosen). */
    fun onControlValueChange(controlIndex: Int, state: Int) = onMidiThread { setControl(controlIndex, state, exclude = -1) }

    /** Sets a control's [state] (global index) and sends its SysEx to every target, if the change sends. */
    private fun setControl(controlIndex: Int, state: Int, exclude: Int) {
        if (controlIndex >= _controlValues.value.size) return
        _controlValues.update { values -> values.toMutableList().also { if (controlIndex < it.size) it[controlIndex] = state } }
        val control = controlAt(controlIndex) ?: return
        if (!ControlMapping.sendsOn(control, state)) return
        val value = ControlMapping.sentValue(control, state) ?: return
        val sysexBytes = SysexParser.build(control.sysex, value) ?: return
        sendToTargets(sysexBytes, 0, exclude)
    }

    /** The control at a global (flattened) index, without building a list (runs per MIDI message). */
    private fun controlAt(globalIndex: Int): ControlSettings? {
        var i = globalIndex
        for (page in _midiConfig.value.pages) {
            if (i < page.controls.size) return page.controls[i]
            i -= page.controls.size
        }
        return null
    }

    private fun controlValuesKey() = PREF_CONTROL_VALUES + ConfigFiles.fileNameFor(_midiConfig.value.configName)

    private fun saveControlValues(values: List<Int>) {
        if (values.isNotEmpty()) prefs.edit().putString(controlValuesKey(), ControlValues.encode(values)).apply()
    }

    fun loadMidiConfig(configName: String) {
        saveControlValues(_controlValues.value) // the config being left: keep its knobs (the debounce may not have run)
        val loadedConfig = SettingsManager.loadSettings(context, configName)
        _midiConfig.value = loadedConfig
        _savedConfig.value = loadedConfig
        prefs.edit().putString(PREF_CONFIG, configName).apply()
        // picks are names: a saved device that isn't plugged in stays picked (null = any connected device)
        _selectedSourceName.value = loadedConfig.selectedSourceDeviceName
        _selectedTargetName.value = loadedConfig.selectedTargetDeviceName
        updateControlValues()
        refreshStatus()
    }

    private fun updateControlValues() {
        val totalKnobs = _midiConfig.value.pages.sumOf { it.controls.size }
        _controlValues.value = ControlValues.decode(prefs.getString(controlValuesKey(), null), totalKnobs)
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
        _savedConfig.value = updatedConfig
        saveControlValues(_controlValues.value) // under the (maybe new) config name too
        // config used by autoconnect/boot
        prefs.edit().putString(PREF_CONFIG, ConfigFiles.fileNameFor(updatedConfig.configName)).apply()
        onMidiThread {
            autoAttempts = 0
            refreshStatus()
        }
    }

    fun updateConfigName(name: String) {
        _midiConfig.value = _midiConfig.value.copy(configName = name)
    }

    fun updateResendPrelude(sysex: String) {
        _midiConfig.update { it.copy(resendPrelude = sysex.trim()) }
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
                    BridgeState.WAITING, "Waiting for the source device\u2026", active = true
                )
                else -> BridgeStatus(BridgeState.WAITING, "Waiting for the target device\u2026", active = true)
            }
        }
    }

    /** Closes the connection without touching autoconnect state (Activity finished, no service running). */
    fun shutdown() = onMidiThread { stopSession() }
}
