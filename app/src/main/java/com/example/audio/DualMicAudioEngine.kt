package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Base64
import androidx.core.content.ContextCompat
import com.example.model.AudioEngineState
import com.example.model.AudioInputDeviceInfo
import com.example.model.DeckBusState
import com.example.model.DeckId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Single hardware microphone capture engine that routes independent, gain-staged
 * PCM feeds to Browser Deck A and Browser Deck B simultaneously without OS call-mode
 * attenuation or audio focus ducking.
 */
class DualMicAudioEngine(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _engineState = MutableStateFlow(
        AudioEngineState(
            hasMicPermission = checkPermission(),
            availableInputs = queryInputDevices()
        )
    )
    val engineState: StateFlow<AudioEngineState> = _engineState.asStateFlow()

    private val _busA = MutableStateFlow(DeckBusState(DeckId.A))
    val busA: StateFlow<DeckBusState> = _busA.asStateFlow()

    private val _busB = MutableStateFlow(DeckBusState(DeckId.B))
    val busB: StateFlow<DeckBusState> = _busB.asStateFlow()

    @Volatile
    private var captureThread: Thread? = null

    @Volatile
    private var isCapturing = false

    private var audioRecord: AudioRecord? = null
    private var focusRequest: AudioFocusRequest? = null

    // Callbacks invoked on capture thread with (deckId, base64Int16Pcm, sampleRate)
    @Volatile
    private var pcmListenerA: ((String, Int) -> Unit)? = null

    @Volatile
    private var pcmListenerB: ((String, Int) -> Unit)? = null

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndRoute()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevicesAndRoute()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
        enforceNoDuckMediaMode()
        refreshDevicesAndRoute()
    }

    fun setPcmListener(deckId: DeckId, listener: ((String, Int) -> Unit)?) {
        when (deckId) {
            DeckId.A -> pcmListenerA = listener
            DeckId.B -> pcmListenerB = listener
        }
    }

    fun setWebMicActive(deckId: DeckId, active: Boolean) {
        updateBus(deckId) { it.copy(webMicActive = active) }
        if (active && checkPermission() && !isCapturing) {
            startEngine()
        }
    }

    fun checkPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun onPermissionChanged(granted: Boolean) {
        _engineState.update {
            it.copy(
                hasMicPermission = granted,
                errorMessage = if (granted) null else it.errorMessage
            )
        }
        if (granted && !isCapturing) {
            startEngine()
        } else if (!granted) {
            stopEngine()
        }
    }

    fun setNoDuckLock(enabled: Boolean) {
        _engineState.update { it.copy(noDuckLockActive = enabled) }
        if (enabled) {
            enforceNoDuckMediaMode()
        } else {
            abandonFocus()
        }
    }

    fun setShoutBoostEnabled(enabled: Boolean) {
        _engineState.update {
            it.copy(
                shoutBoostEnabled = enabled,
                isShouting = if (!enabled) false else it.isShouting,
                shoutMultiplier = if (!enabled) 1.0f else it.shoutMultiplier
            )
        }
    }

    fun selectInputDevice(deviceId: Int?) {
        _engineState.update { it.copy(selectedDeviceId = deviceId) }
        refreshDevicesAndRoute()
        audioRecord?.let { record ->
            val target = resolvePreferredDevice(deviceId)
            record.preferredDevice = target
        }
    }

    fun setMicGain(deckId: DeckId, gain: Float) {
        updateBus(deckId) { it.copy(micGain = gain.coerceIn(0f, 3f)) }
    }

    fun setMicMuted(deckId: DeckId, muted: Boolean) {
        updateBus(deckId) { it.copy(micMuted = muted) }
    }

    fun setNoiseGate(deckId: DeckId, enabled: Boolean) {
        updateBus(deckId) { it.copy(micNoiseGate = enabled) }
    }

    fun setOutputVolume(deckId: DeckId, volume: Float) {
        updateBus(deckId) { it.copy(outputVolume = volume.coerceIn(0f, 2f)) }
    }

    fun boostBoth2x() {
        updateBus(DeckId.A) {
            it.copy(micGain = 2.0f, outputVolume = 2.0f, micMuted = false, outputMuted = false)
        }
        updateBus(DeckId.B) {
            it.copy(micGain = 2.0f, outputVolume = 2.0f, micMuted = false, outputMuted = false)
        }
        if (_engineState.value.noDuckLockActive) {
            enforceNoDuckMediaMode()
        }
    }

    fun setOutputMuted(deckId: DeckId, muted: Boolean) {
        updateBus(deckId) { it.copy(outputMuted = muted) }
    }

    /**
     * Keeps Android in MODE_NORMAL so headphones never switch to low-bandwidth
     * SCO call audio and background/browser playback never gets ducked.
     */
    fun enforceNoDuckMediaMode() {
        try {
            if (audioManager.mode != AudioManager.MODE_NORMAL) {
                audioManager.mode = AudioManager.MODE_NORMAL
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { /* Intentionally ignore ducking requests */ }
                    .build()
                focusRequest = req
                audioManager.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager.requestAudioFocus(
                    { /* Intentionally ignore ducking requests */ },
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
        } catch (_: SecurityException) {
            // Device policy prevented mode/focus change; keep running normally.
        }
    }

    private fun abandonFocus() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            }
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun startEngine() {
        if (isCapturing) return
        if (!checkPermission()) {
            _engineState.update {
                it.copy(
                    hasMicPermission = false,
                    errorMessage = "Microphone permission is required for the single-mic splitter."
                )
            }
            return
        }

        if (_engineState.value.noDuckLockActive) {
            enforceNoDuckMediaMode()
        }

        val candidateRates = listOf(48000, 44100, 16000)
        var initializedRecord: AudioRecord? = null
        var chosenRate = 48000
        var chosenBufferSize = 0

        for (rate in candidateRates) {
            val minBuf = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) continue
            val bufSize = max(minBuf * 2, rate / 10 * 2)
            try {
                // Using AudioSource.MIC (not VOICE_COMMUNICATION) prevents OS echo-canceller
                // attenuation and keeps headphone stereo music at full volume.
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    initializedRecord = rec
                    chosenRate = rate
                    chosenBufferSize = bufSize
                    break
                } else {
                    rec.release()
                }
            } catch (_: Exception) {
                // Try next sample rate
            }
        }

        if (initializedRecord == null) {
            _engineState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Could not initialize hardware microphone input."
                )
            }
            return
        }

        val preferred = resolvePreferredDevice(_engineState.value.selectedDeviceId)
        initializedRecord.preferredDevice = preferred
        audioRecord = initializedRecord
        isCapturing = true

        _engineState.update {
            it.copy(
                hasMicPermission = true,
                isRunning = true,
                sampleRateHz = chosenRate,
                activeInputLabel = preferred?.let { dev -> formatDeviceName(dev) }
                    ?: "Built-in / Default Mic",
                errorMessage = null
            )
        }

        val chunkSamples = max(256, chosenRate / 50) // ~20ms ultra-low-latency frame
        val readBuf = ShortArray(chunkSamples)
        val outBufA = ShortArray(chunkSamples)
        val outBufB = ShortArray(chunkSamples)
        val pcmBytesA = ByteArray(chunkSamples * 2)
        val pcmBytesB = ByteArray(chunkSamples * 2)
        val waveRing = FloatArray(32)
        var waveIndex = 0
        var lastUiUpdateMs = 0L
        var shoutEnv = 0f
        val normTanh = kotlin.math.tanh(1.15)
        val shoutTanh = kotlin.math.tanh(1.55)

        captureThread = thread(start = true, name = "DualMicSplitter") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            try {
                initializedRecord.startRecording()
                while (isCapturing) {
                    val read = initializedRecord.read(readBuf, 0, readBuf.size)
                    if (read <= 0) {
                        if (read < 0) Thread.sleep(6)
                        continue
                    }

                    val engineSnapshot = _engineState.value
                    val stateBusA = _busA.value
                    val stateBusB = _busB.value

                    // First pass: measure raw loudness instantly so shout boost fires on the SAME frame
                    var sumSqRaw = 0.0
                    var peakRaw = 0
                    for (i in 0 until read) {
                        val s = readBuf[i].toInt()
                        val absS = abs(s)
                        if (absS > peakRaw) peakRaw = absS
                        sumSqRaw += s.toDouble() * s.toDouble()
                    }
                    val rmsRaw = sqrt(sumSqRaw / read) / 32768.0

                    // Dynamic Shout Turbo 2x envelope follower (ultra-fast attack, smooth release)
                    val shoutThresholdRms = 0.13
                    val shoutThresholdPeak = 13500
                    val shoutTriggered = engineSnapshot.shoutBoostEnabled &&
                        (rmsRaw >= shoutThresholdRms || peakRaw >= shoutThresholdPeak)

                    shoutEnv = if (engineSnapshot.shoutBoostEnabled) {
                        if (shoutTriggered) {
                            val intensity = ((max(rmsRaw / 0.28, peakRaw / 28000.0)).toFloat()).coerceIn(0.65f, 1.0f)
                            max(shoutEnv, intensity)
                        } else {
                            (shoutEnv * 0.88f).let { if (it < 0.04f) 0f else it }
                        }
                    } else {
                        0f
                    }
                    val shoutMult = 1.0f + shoutEnv
                    val isShoutFrame = shoutEnv > 0.2f
                    val drive = if (isShoutFrame) 1.55 else 1.15
                    val invDenom = 1.0 / (if (isShoutFrame) shoutTanh else normTanh)

                    val effectiveGainA = (stateBusA.micGain * shoutMult).toDouble() / 32768.0
                    val effectiveGainB = (stateBusB.micGain * shoutMult).toDouble() / 32768.0
                    val muteA = stateBusA.micMuted
                    val muteB = stateBusB.micMuted
                    val gateA = stateBusA.micNoiseGate
                    val gateB = stateBusB.micNoiseGate

                    var sumSqA = 0.0
                    var sumSqB = 0.0
                    val gateThreshold = 420

                    for (i in 0 until read) {
                        val s = readBuf[i].toInt()
                        val absS = abs(s)

                        val scaledA = if (muteA || (gateA && absS < gateThreshold)) 0
                        else fastSoftLimit(s, effectiveGainA, drive, invDenom)
                        outBufA[i] = scaledA.toShort()
                        sumSqA += scaledA.toDouble() * scaledA.toDouble()

                        val scaledB = if (muteB || (gateB && absS < gateThreshold)) 0
                        else fastSoftLimit(s, effectiveGainB, drive, invDenom)
                        outBufB[i] = scaledB.toShort()
                        sumSqB += scaledB.toDouble() * scaledB.toDouble()
                    }

                    // Synchronized zero-allocation dispatch so BOTH browsers transmit instantly together
                    val listenerA = pcmListenerA
                    val listenerB = pcmListenerB
                    val sendA = stateBusA.webMicActive && !muteA && listenerA != null
                    val sendB = stateBusB.webMicActive && !muteB && listenerB != null
                    if (sendA || sendB) {
                        val payloadA = if (sendA) encodePcmFast(outBufA, read, pcmBytesA) else null
                        val payloadB = if (sendB) encodePcmFast(outBufB, read, pcmBytesB) else null
                        mainHandler.post {
                            if (payloadA != null) listenerA?.invoke(payloadA, chosenRate)
                            if (payloadB != null) listenerB?.invoke(payloadB, chosenRate)
                        }
                    }

                    // Throttle UI meter updates to ~18 fps to keep WebView scrolling silky smooth
                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdateMs >= 55L) {
                        lastUiUpdateMs = now
                        val rmsA = sqrt(sumSqA / read) / 32768.0
                        val rmsB = sqrt(sumSqB / read) / 32768.0

                        val normRaw = (rmsRaw * 4.2).toFloat().coerceIn(0f, 1f)
                        val normA = (rmsA * 4.2).toFloat().coerceIn(0f, 1f)
                        val normB = (rmsB * 4.2).toFloat().coerceIn(0f, 1f)
                        val db = if (peakRaw <= 1) -60f else (20.0 * log10(peakRaw / 32768.0)).toFloat().coerceIn(-60f, 0f)

                        waveRing[waveIndex] = normRaw
                        waveIndex = (waveIndex + 1) % waveRing.size
                        val orderedWave = List(waveRing.size) { idx ->
                            waveRing[(waveIndex + idx) % waveRing.size]
                        }

                        _engineState.update {
                            it.copy(
                                rawMicLevel = normRaw,
                                rawPeakDb = db,
                                waveform = orderedWave,
                                isShouting = shoutEnv > 0.25f,
                                shoutMultiplier = shoutMult
                            )
                        }
                        _busA.update { it.copy(micLevel = normA) }
                        _busB.update { it.copy(micLevel = normB) }
                    }
                }
            } catch (e: Exception) {
                _engineState.update {
                    it.copy(
                        isRunning = false,
                        isShouting = false,
                        shoutMultiplier = 1.0f,
                        errorMessage = e.localizedMessage ?: "Audio capture stopped unexpectedly."
                    )
                }
            } finally {
                isCapturing = false
                try {
                    initializedRecord.stop()
                } catch (_: Exception) {
                }
                try {
                    initializedRecord.release()
                } catch (_: Exception) {
                }
                if (audioRecord === initializedRecord) {
                    audioRecord = null
                }
                _engineState.update {
                    it.copy(
                        isRunning = false,
                        isShouting = false,
                        shoutMultiplier = 1.0f,
                        rawMicLevel = 0f,
                        rawPeakDb = -60f,
                        waveform = List(32) { 0f }
                    )
                }
                _busA.update { it.copy(micLevel = 0f) }
                _busB.update { it.copy(micLevel = 0f) }
            }
        }
    }

    fun stopEngine() {
        isCapturing = false
        captureThread?.interrupt()
        captureThread = null
    }

    fun release() {
        stopEngine()
        abandonFocus()
        try {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        } catch (_: Exception) {
        }
    }

    private fun updateBus(deckId: DeckId, transform: (DeckBusState) -> DeckBusState) {
        when (deckId) {
            DeckId.A -> _busA.update(transform)
            DeckId.B -> _busB.update(transform)
        }
    }

    private fun refreshDevicesAndRoute() {
        val inputs = queryInputDevices()
        val selectedId = _engineState.value.selectedDeviceId
        val preferred = resolvePreferredDevice(selectedId)
        val activeLabel = when {
            preferred != null -> formatDeviceName(preferred)
            else -> inputs.firstOrNull()?.name ?: "Built-in Mic"
        }
        _engineState.update {
            it.copy(
                availableInputs = inputs,
                activeInputLabel = activeLabel
            )
        }
        audioRecord?.let { rec ->
            rec.preferredDevice = preferred
        }
    }

    private fun queryInputDevices(): List<AudioInputDeviceInfo> {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return devices.map { info ->
            val typeLabel = deviceTypeLabel(info.type)
            val isExternal = isHeadsetOrExternalType(info.type)
            val rawName = info.productName?.toString()?.trim().orEmpty()
            val display = if (rawName.isNotEmpty() && !rawName.equals("android", ignoreCase = true)) {
                "$rawName ($typeLabel)"
            } else {
                typeLabel
            }
            AudioInputDeviceInfo(
                id = info.id,
                name = display,
                typeLabel = typeLabel,
                isHeadsetOrExternal = isExternal
            )
        }.sortedByDescending { it.isHeadsetOrExternal }
    }

    private fun resolvePreferredDevice(selectedId: Int?): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        if (selectedId != null) {
            devices.firstOrNull { it.id == selectedId }?.let { return it }
        }
        // Auto mode: prioritize wired headset, USB headset, Bluetooth headset over built-in mic
        return devices.firstOrNull { isHeadsetOrExternalType(it.type) }
            ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            ?: devices.firstOrNull()
    }

    private fun isHeadsetOrExternalType(type: Int): Boolean {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            type == AudioDeviceInfo.TYPE_LINE_DIGITAL
    }

    private fun deviceTypeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset Mic"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset Mic"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio Input"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Headset"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "LE Audio Headset"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Mic"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony Mic"
        else -> "Audio Input"
    }

    private fun formatDeviceName(info: AudioDeviceInfo): String {
        val typeLabel = deviceTypeLabel(info.type)
        val rawName = info.productName?.toString()?.trim().orEmpty()
        return if (rawName.isNotEmpty() && !rawName.equals("android", ignoreCase = true)) {
            "$rawName ($typeLabel)"
        } else {
            typeLabel
        }
    }

    private fun fastSoftLimit(sample: Int, gainDiv32768: Double, drive: Double, invDenom: Double): Int {
        if (sample == 0 || gainDiv32768 <= 0.0) return 0
        val x = sample * gainDiv32768 * drive
        // Fast rational tanh approximation for ultra-low CPU load in the 20ms hot loop
        val limited = when {
            x > 3.0 -> 1.0
            x < -3.0 -> -1.0
            else -> {
                val x2 = x * x
                (x * (27.0 + x2) / (27.0 + 9.0 * x2)) * invDenom
            }
        }
        return (limited * 32767.0).toInt().coerceIn(-32767, 32767)
    }

    private fun encodePcmFast(samples: ShortArray, count: Int, scratch: ByteArray): String {
        var j = 0
        for (i in 0 until count) {
            val s = samples[i].toInt()
            scratch[j++] = (s and 0xFF).toByte()
            scratch[j++] = ((s ushr 8) and 0xFF).toByte()
        }
        return Base64.encodeToString(scratch, 0, j, Base64.NO_WRAP)
    }
}
