package barsikbarbosik.midimapper

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide MIDI engine (kept under the old ViewModel name so the UI code is unchanged).
 * It is a singleton, not an androidx ViewModel, so it outlives the Activity: [MidiService] keeps the
 * process alive and the connection stays up with the screen off or the app closed.
 */
class MidiViewModel private constructor(private val context: Context) {
    companion object {
        @Volatile
        private var instance: MidiViewModel? = null

        fun get(context: Context): MidiViewModel =
            instance ?: synchronized(this) {
                instance ?: MidiViewModel(context.applicationContext).also { instance = it }
            }

        private const val PREFS = "midimapper_prefs"
        private const val PREF_AUTO_CONNECT = "auto_connect"
        private const val PREF_REVERSE = "reverse_routing"
        private const val PREF_CONFIG = "last_config_file"
        private const val MAX_AUTO_ATTEMPTS = 10
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val midiManager = context.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private lateinit var wakeLock: PowerManager.WakeLock

    private val _autoConnect = MutableStateFlow(prefs.getBoolean(PREF_AUTO_CONNECT, false))
    val autoConnect: StateFlow<Boolean> = _autoConnect.asStateFlow()

    /** True after the user pressed Disconnect: autoconnect stays quiet until they connect again or toggle it. */
    private var userDisconnected = false
    private var autoJob: Job? = null
    private var autoAttempts = 0

    private val _devices = MutableStateFlow<List<MidiDeviceInfo>>(emptyList())
    val devices: StateFlow<List<MidiDeviceInfo>> = _devices.asStateFlow()

    private val _selectedSourceDevice = MutableStateFlow<MidiDeviceInfo?>(null)
    val selectedSourceDevice: StateFlow<MidiDeviceInfo?> = _selectedSourceDevice.asStateFlow()

    private val _selectedTargetDevice = MutableStateFlow<MidiDeviceInfo?>(null)
    val selectedTargetDevice: StateFlow<MidiDeviceInfo?> = _selectedTargetDevice.asStateFlow()

    private val _midiConfig = MutableStateFlow(MidiConfig())
    val midiConfig: StateFlow<MidiConfig> = _midiConfig.asStateFlow()

    private val _learningKnobIndex = MutableStateFlow<Pair<Int, Int>?>(null)

    private val _learnedCc = MutableStateFlow<Int?>(null)
    val learnedCc: StateFlow<Int?> = _learnedCc.asStateFlow()

    private val _knobValues = MutableStateFlow(emptyList<Int>())
    val knobValues: StateFlow<List<Int>> = _knobValues.asStateFlow()

    private val _connectionStatus = MutableStateFlow("Not Connected")
    val connectionStatus: StateFlow<String> = _connectionStatus.asStateFlow()

    private val _receivedMidiMessages = MutableStateFlow<List<String>>(emptyList())
    val receivedMidiMessages: StateFlow<List<String>> = _receivedMidiMessages.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _reverseRouting = MutableStateFlow(prefs.getBoolean(PREF_REVERSE, false))
    val reverseRouting: StateFlow<Boolean> = _reverseRouting.asStateFlow()

    private var sourceOutputPort: MidiOutputPort? = null
    private var targetInputPort: MidiInputPort? = null
    private var sourceInputPort: MidiInputPort? = null   // reverse path: target -> source
    private var targetOutputPort: MidiOutputPort? = null // reverse path: target -> source
    private var sourceMidiDevice: MidiDevice? = null
    private var targetMidiDevice: MidiDevice? = null
    private var connectedIds: Pair<Int, Int> = -1 to -1 // MidiDeviceInfo ids of source / target in use
    private var connectionId = 0 // bumped on every connect/disconnect: late open callbacks of an old connection are discarded
    @Volatile
    private var ignoringMidi = false

    val messageReceiver: MidiReceiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            if (ignoringMidi) return

            scope.launch {
                val newMessage = msg.sliceArray(offset until offset + count)
                    .joinToString(" ") { "%02X".format(it) }
                val currentMessages = _receivedMidiMessages.value.toMutableList()
                currentMessages.add(newMessage)
                if (currentMessages.size > 5) {
                    currentMessages.removeAt(0)
                }
                _receivedMidiMessages.value = currentMessages

                val learningIndices = _learningKnobIndex.value
                if (learningIndices != null) {
                    val (pageIndex, knobIndex) = learningIndices
                    if (msg[offset].toInt() and 0xF0 == 0xB0) { // Control Change
                        val cc = msg[offset + 1].toInt()
                        _learnedCc.value = cc
                        val currentSettings =
                            _midiConfig.value.pages[pageIndex].knobSettings[knobIndex]
                        updateKnobSetting(
                            pageIndex,
                            knobIndex,
                            currentSettings.copy(cc = cc)
                        )
                        _learningKnobIndex.value = null
                    }
                } else { // Not in learning mode
                    val statusByte = msg[offset].toInt() and 0xFF
                    var forwardedAutomatically = true // Flag to determine if the message was forwarded
                    
                    if ((statusByte and 0xF0) == 0xB0) { // It's a Control Change message
                        val cc = msg[offset + 1].toInt()
                        val value = msg[offset + 2].toInt()

                        var globalKnobIndex = 0
                        var knobFound = false // Changed from knobFoundAndSysexHandled

                        // Search for a mapped knob
                        for (pageIndex in _midiConfig.value.pages.indices) {
                            val page = _midiConfig.value.pages[pageIndex]
                            for (knobIndexInPage in page.knobSettings.indices) {
                                val knobSetting = page.knobSettings[knobIndexInPage]
                                if (knobSetting.cc == cc) {
                                    // Found a mapped knob for the incoming CC
                                    onKnobValueChange(globalKnobIndex, value) // Update value and send SysEx if applicable

                                    if (knobSetting.sysex.isNotBlank()) {
                                        // If SysEx was sent by onKnobValueChange, don't forward the original CC.
                                        forwardedAutomatically = false
                                    } else {
                                        // If no SysEx was sent, then the original CC should be forwarded.
                                        forwardedAutomatically = true
                                    }
                                    knobFound = true
                                    break // Found the knob, no need to check other knobs
                                }
                                globalKnobIndex++
                            }
                            if (knobFound) {
                                break // Knob found, exit page loop
                            }
                        }
                    }

                    // If the message was not a SysEx-mapped CC, or if it was not a CC at all, forward it directly.
                    if (forwardedAutomatically) {
                        targetInputPort?.send(msg, offset, count, timestamp)
                    }
                }
            }
        }
    }

    /** Plain pass-through from target to source (no mapping), active only when reverse routing is on. */
    private val reverseReceiver: MidiReceiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            if (ignoringMidi || !_reverseRouting.value) return
            logMessage("T>S", msg, offset, count)
            try {
                sourceInputPort?.send(msg, offset, count, timestamp)
            } catch (e: java.io.IOException) {
                e.printStackTrace()
            }
        }
    }

    private fun logMessage(prefix: String, msg: ByteArray, offset: Int, count: Int) {
        val text = prefix + " " + msg.sliceArray(offset until offset + count)
            .joinToString(" ") { "%02X".format(it) }
        scope.launch {
            _receivedMidiMessages.value = (_receivedMidiMessages.value + text).takeLast(5)
        }
    }

    fun setReverseRouting(enabled: Boolean) {
        _reverseRouting.value = enabled
        prefs.edit().putBoolean(PREF_REVERSE, enabled).apply()
    }

    /** Enable/disable headless mode: autoconnect to the saved devices + foreground service (also started at boot). */
    fun setAutoConnect(enabled: Boolean) {
        if (enabled) {
            // the devices to reconnect to are the ones saved in the config: save the current selection now
            val src = _selectedSourceDevice.value
            val dst = _selectedTargetDevice.value
            if (src == null || dst == null) {
                _connectionError.value = "Select source and target first"
                return
            }
            _connectionError.value = null
            saveMidiConfig(src, dst)
        }
        _autoConnect.value = enabled
        prefs.edit().putBoolean(PREF_AUTO_CONNECT, enabled).apply()
        if (enabled) {
            userDisconnected = false
            autoAttempts = 0
            MidiService.start(context)
            scheduleAutoConnect()
        } else {
            autoJob?.cancel()
            MidiService.stop(context)
        }
    }

    init {
        // not SCREEN_DIM: the screen may stay off (headless); only the CPU must stay awake
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MidiMapper::MidiWakeLock")

        _devices.value = midiManager.devices.toList()

        midiManager.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(device: MidiDeviceInfo) {
                _devices.value = midiManager.devices.toList()
                autoAttempts = 0
                scheduleAutoConnect()
            }

            override fun onDeviceRemoved(device: MidiDeviceInfo) {
                _devices.value = midiManager.devices.toList()
                // an unplugged device that is in use: release everything (autoconnect reconnects on replug)
                if (device.id == connectedIds.first || device.id == connectedIds.second) release()
            }
        }, null)

        loadMidiConfig(prefs.getString(PREF_CONFIG, null) ?: "Default.json")
        scheduleAutoConnect()
    }

    /** Debounced: both devices of a pair rarely show up in the same instant, and a fresh USB device needs a moment. */
    private fun scheduleAutoConnect(delayMs: Long = 700) {
        if (!_autoConnect.value) return
        autoJob?.cancel()
        autoJob = scope.launch {
            delay(delayMs)
            tryAutoConnect()
        }
    }

    private fun tryAutoConnect() {
        if (!_autoConnect.value || userDisconnected || connectedIds.first != -1) return
        val cfg = _midiConfig.value
        val srcName = cfg.selectedSourceDeviceName ?: return
        val dstName = cfg.selectedTargetDeviceName ?: return
        val live = midiManager.devices
        val src = live.firstOrNull { stableName(it) == stableName(srcName) } ?: return
        val dst = live.firstOrNull { stableName(it) == stableName(dstName) } ?: return
        if (autoAttempts++ >= MAX_AUTO_ATTEMPTS) return
        doConnect(src, dst)
    }

    /** USB device names carry a per-plug counter ("... Series#645 MIDI 1.0"): drop it so a replugged device matches. */
    private fun stableName(info: MidiDeviceInfo): String =
        stableName(info.properties.getString(MidiDeviceInfo.PROPERTY_NAME))

    private fun stableName(name: String?): String =
        (name ?: "").replace(Regex("#\\d+"), "")

    /** The selected MidiDeviceInfo can be stale (device replugged: new id). Find the live one. */
    private fun resolveDevice(info: MidiDeviceInfo): MidiDeviceInfo? {
        val live = midiManager.devices
        return live.firstOrNull { it.id == info.id }
            ?: live.firstOrNull { stableName(it) == stableName(info) }
    }

    fun selectSource(info: MidiDeviceInfo?) { _selectedSourceDevice.value = info }

    fun selectTarget(info: MidiDeviceInfo?) { _selectedTargetDevice.value = info }

    /** Manual connect from the UI. */
    fun connect(sourceInfo: MidiDeviceInfo, targetInfo: MidiDeviceInfo) {
        userDisconnected = false
        autoAttempts = 0
        if (_autoConnect.value) saveMidiConfig(sourceInfo, targetInfo) // headless mode follows the last used pair
        doConnect(sourceInfo, targetInfo)
    }

    private fun doConnect(sourceInfo: MidiDeviceInfo, targetInfo: MidiDeviceInfo) {
        release() // release anything left from an earlier connection
        _devices.value = midiManager.devices.toList()
        val sourceDevice = resolveDevice(sourceInfo)
        val targetDevice = resolveDevice(targetInfo)
        if (sourceDevice == null || targetDevice == null) {
            _connectionError.value = "Device not found (unplugged?). Select it again."
            return
        }
        _selectedSourceDevice.value = sourceDevice
        _selectedTargetDevice.value = targetDevice
        _connectionError.value = null
        try {
            openConnection(sourceDevice, targetDevice)
        } catch (e: Exception) {
            e.printStackTrace()
            release()
            _connectionError.value = "Connect failed: ${e.message}"
            scheduleAutoConnect(3000)
        }
    }

    /** A device failed to open (busy / just replugged): drop the half-open connection and let autoconnect retry. */
    private fun openFailed(id: Int) {
        if (id != connectionId) return
        release()
        _connectionError.value = "Could not open MIDI device"
        scheduleAutoConnect(3000)
    }

    private fun openConnection(sourceDevice: MidiDeviceInfo, targetDevice: MidiDeviceInfo) {
        ignoringMidi = true
        connectedIds = sourceDevice.id to targetDevice.id
        val id = connectionId
        val sourcePort = sourceDevice.ports.first { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }
        midiManager.openDevice(sourceDevice, { device ->
            if (device == null) { openFailed(id); return@openDevice }
            if (id != connectionId) { device.close(); return@openDevice }
            sourceMidiDevice = device
            sourceOutputPort = device.openOutputPort(sourcePort.portNumber)
            val framer = MidiFramer(messageReceiver)
            sourceOutputPort?.connect(framer)
            // Optional reverse path: source needs an input port (not all devices have one)
            sourceInputPort = sourceDevice.ports
                .firstOrNull { it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }
                ?.let { device.openInputPort(it.portNumber) }
            _connectionStatus.value =
                "Connected source:\n${sourceDevice.properties.getString(MidiDeviceInfo.PROPERTY_NAME)}\nConnected target:\n${
                    targetDevice.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                }"
        }, null)

        val targetPort = targetDevice.ports.first { it.type == MidiDeviceInfo.PortInfo.TYPE_INPUT }
        midiManager.openDevice(targetDevice, { device ->
            if (device == null) { openFailed(id); return@openDevice }
            if (id != connectionId) { device.close(); return@openDevice }
            targetMidiDevice = device
            targetInputPort = device.openInputPort(targetPort.portNumber)
            // Optional reverse path: target needs an output port
            targetOutputPort = targetDevice.ports
                .firstOrNull { it.type == MidiDeviceInfo.PortInfo.TYPE_OUTPUT }
                ?.let { device.openOutputPort(it.portNumber) }
            targetOutputPort?.connect(MidiFramer(reverseReceiver))
        }, null)

        if (!wakeLock.isHeld) { // Acquire WakeLock on connect
            wakeLock.acquire()
        }

        scope.launch {
            delay(500) // Ignore midi messages for 500ms
            ignoringMidi = false
        }
    }

    /** Manual disconnect from the UI: autoconnect stays quiet until the user connects again. */
    fun disconnect() {
        userDisconnected = true
        release()
    }

    private fun release() {
        connectionId++
        connectedIds = -1 to -1
        sourceOutputPort?.close()
        targetInputPort?.close()
        sourceInputPort?.close()
        targetOutputPort?.close()
        // close the devices too, so the USB connections are really released
        sourceMidiDevice?.close()
        targetMidiDevice?.close()
        sourceMidiDevice = null
        targetMidiDevice = null
        sourceOutputPort = null
        targetInputPort = null
        sourceInputPort = null
        targetOutputPort = null
        _connectionStatus.value = "Not Connected"
        if (wakeLock.isHeld) { // Release WakeLock on disconnect
            wakeLock.release()
        }
    }

    fun startLearning(pageIndex: Int, knobIndex: Int) {
        _learningKnobIndex.value = pageIndex to knobIndex
        _learnedCc.value = null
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
            _midiConfig.value = currentConfig.copy(pages = newPages)
        }
    }

    fun addPage() {
        val currentConfig = _midiConfig.value
        val newPage = defaultKnobPage(currentConfig.pages.size + 1)
        _midiConfig.value = currentConfig.copy(pages = currentConfig.pages + newPage)
        updateKnobValues()
    }

    fun onKnobValueChange(knobIndex: Int, value: Int) {
        val currentKnobValues = _knobValues.value.toMutableList()
        if (knobIndex < currentKnobValues.size) {
            currentKnobValues[knobIndex] = value
            _knobValues.value = currentKnobValues
            sendMidiMessage(knobIndex, value)
        }
    }

    private fun sendMidiMessage(knobIndex: Int, value: Int) {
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
        val sysexBytes = SysexParser.build(knobSetting.sysex, value.coerceIn(knobSetting.minValue, knobSetting.maxValue))
            ?: return
        targetInputPort?.send(sysexBytes, 0, sysexBytes.size)
    }

    fun loadMidiConfig(configName: String) {
        val loadedConfig = SettingsManager.loadSettings(context, configName)
        _midiConfig.value = loadedConfig
        prefs.edit().putString(PREF_CONFIG, configName).apply()

        _selectedSourceDevice.value = _devices.value.find { device ->
            loadedConfig.selectedSourceDeviceName != null &&
                stableName(device) == stableName(loadedConfig.selectedSourceDeviceName)
        }
        _selectedTargetDevice.value = _devices.value.find { device ->
            loadedConfig.selectedTargetDeviceName != null &&
                stableName(device) == stableName(loadedConfig.selectedTargetDeviceName)
        }
        updateKnobValues()
    }

    private fun updateKnobValues() {
        val totalKnobs = _midiConfig.value.pages.sumOf { it.knobSettings.size }
        _knobValues.value = List(totalKnobs) { 0 }
    }

    fun getAvailableConfigs(): List<String> {
        return SettingsManager.getAvailableConfigs(context)
    }

    fun saveMidiConfig(source: MidiDeviceInfo?, target: MidiDeviceInfo?) {
        val updatedConfig = _midiConfig.value.copy(
            selectedSourceDeviceName = source?.properties?.getString(MidiDeviceInfo.PROPERTY_NAME),
            selectedTargetDeviceName = target?.properties?.getString(MidiDeviceInfo.PROPERTY_NAME)
        )
        SettingsManager.saveSettings(context, updatedConfig)
        _midiConfig.value = updatedConfig // Update ViewModel's midiConfig with new device names
        prefs.edit().putString(PREF_CONFIG, "${updatedConfig.configName}.json").apply() // config used by autoconnect/boot
        autoAttempts = 0
        scheduleAutoConnect()
    }

    fun updateConfigName(name: String) {
        _midiConfig.value = _midiConfig.value.copy(configName = name)
    }

    /** Closes the connection without touching autoconnect state (Activity finished, no service running). */
    fun shutdown() {
        release()
    }
}