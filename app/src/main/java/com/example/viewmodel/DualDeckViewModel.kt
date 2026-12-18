package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.DualMicAudioEngine
import com.example.browser.DeckWebViewController
import com.example.extensions.ExtensionManager
import com.example.model.AppDestination
import com.example.model.AudioEngineState
import com.example.model.BrowserDeckState
import com.example.model.DeckBusState
import com.example.model.DeckId
import com.example.model.ExtensionImportState
import com.example.model.InstalledExtension
import com.example.model.QuickBookmark
import com.example.model.SplitLayoutMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DualDeckViewModel(application: Application) : AndroidViewModel(application) {

    val audioEngine = DualMicAudioEngine(application.applicationContext)
    val extensionManager = ExtensionManager(application.applicationContext)

    val deckAController = DeckWebViewController(
        context = application.applicationContext,
        deckId = DeckId.A,
        audioEngine = audioEngine,
        extensionManager = extensionManager
    )

    val deckBController = DeckWebViewController(
        context = application.applicationContext,
        deckId = DeckId.B,
        audioEngine = audioEngine,
        extensionManager = extensionManager
    )

    val audioState: StateFlow<AudioEngineState> = audioEngine.engineState
    val busA: StateFlow<DeckBusState> = audioEngine.busA
    val busB: StateFlow<DeckBusState> = audioEngine.busB

    val deckAState: StateFlow<BrowserDeckState> = deckAController.state
    val deckBState: StateFlow<BrowserDeckState> = deckBController.state

    val extensionsA: StateFlow<List<InstalledExtension>> = extensionManager.extensionsA
    val extensionsB: StateFlow<List<InstalledExtension>> = extensionManager.extensionsB

    private val _destination = MutableStateFlow(AppDestination.BROWSERS)
    val destination: StateFlow<AppDestination> = _destination.asStateFlow()

    private val _layoutMode = MutableStateFlow(SplitLayoutMode.SPLIT)
    val layoutMode: StateFlow<SplitLayoutMode> = _layoutMode.asStateFlow()

    private val _splitRatio = MutableStateFlow(0.5f)
    val splitRatio: StateFlow<Float> = _splitRatio.asStateFlow()

    private val _selectedExtensionDeck = MutableStateFlow(DeckId.A)
    val selectedExtensionDeck: StateFlow<DeckId> = _selectedExtensionDeck.asStateFlow()

    private val _importState = MutableStateFlow<ExtensionImportState>(ExtensionImportState.Idle)
    val importState: StateFlow<ExtensionImportState> = _importState.asStateFlow()

    private val _activePopupExtension = MutableStateFlow<InstalledExtension?>(null)
    val activePopupExtension: StateFlow<InstalledExtension?> = _activePopupExtension.asStateFlow()

    private val _inspectedExtension = MutableStateFlow<InstalledExtension?>(null)
    val inspectedExtension: StateFlow<InstalledExtension?> = _inspectedExtension.asStateFlow()

    val quickBookmarks = listOf(
        QuickBookmark("YouTube", "Media & audio", "https://m.youtube.com"),
        QuickBookmark("Mic Test", "Verify live Bus", "https://mictests.com"),
        QuickBookmark("WebRTC Test", "Dual stream check", "https://webcamtests.com/check"),
        QuickBookmark("DuckDuckGo", "Private search", "https://duckduckgo.com"),
        QuickBookmark("SoundCloud", "Background audio", "https://m.soundcloud.com"),
        QuickBookmark("Wikipedia", "Fast reading", "https://en.m.wikipedia.org")
    )

    fun setDestination(dest: AppDestination) {
        _destination.value = dest
    }

    fun openExtensionsForDeck(deckId: DeckId) {
        _selectedExtensionDeck.value = deckId
        _destination.value = AppDestination.EXTENSIONS
    }

    fun selectExtensionDeck(deckId: DeckId) {
        _selectedExtensionDeck.value = deckId
    }

    fun setLayoutMode(mode: SplitLayoutMode) {
        _layoutMode.value = mode
    }

    fun cycleLayoutMode() {
        _layoutMode.value = when (_layoutMode.value) {
            SplitLayoutMode.SPLIT -> SplitLayoutMode.FULL_A
            SplitLayoutMode.FULL_A -> SplitLayoutMode.FULL_B
            SplitLayoutMode.FULL_B -> SplitLayoutMode.SPLIT
        }
    }

    fun updateSplitRatio(deltaFraction: Float) {
        _splitRatio.value = (_splitRatio.value + deltaFraction).coerceIn(0.28f, 0.72f)
    }

    fun controllerFor(deckId: DeckId): DeckWebViewController =
        if (deckId == DeckId.A) deckAController else deckBController

    fun loadUrl(deckId: DeckId, input: String) {
        controllerFor(deckId).loadUrl(input)
    }

    fun setMicGain(deckId: DeckId, gain: Float) {
        audioEngine.setMicGain(deckId, gain)
    }

    fun toggleMicMute(deckId: DeckId) {
        val current = if (deckId == DeckId.A) busA.value.micMuted else busB.value.micMuted
        audioEngine.setMicMuted(deckId, !current)
    }

    fun toggleNoiseGate(deckId: DeckId) {
        val current = if (deckId == DeckId.A) busA.value.micNoiseGate else busB.value.micNoiseGate
        audioEngine.setNoiseGate(deckId, !current)
    }

    fun setOutputVolume(deckId: DeckId, volume: Float) {
        audioEngine.setOutputVolume(deckId, volume)
        val muted = if (deckId == DeckId.A) busA.value.outputMuted else busB.value.outputMuted
        controllerFor(deckId).applyOutputVolume(volume, muted)
    }

    fun toggleOutputMute(deckId: DeckId) {
        val bus = if (deckId == DeckId.A) busA.value else busB.value
        val nextMuted = !bus.outputMuted
        audioEngine.setOutputMuted(deckId, nextMuted)
        controllerFor(deckId).applyOutputVolume(bus.outputVolume, nextMuted)
    }

    fun boostBoth2x() {
        audioEngine.boostBoth2x()
        deckAController.applyOutputVolume(2.0f, false)
        deckBController.applyOutputVolume(2.0f, false)
    }

    fun importExtensionZip(deckId: DeckId, uri: Uri) {
        viewModelScope.launch {
            _importState.value = ExtensionImportState.Importing
            val result = extensionManager.importZipExtension(deckId, uri)
            _importState.value = result.fold(
                onSuccess = { ext ->
                    controllerFor(deckId).reinjectActiveExtensions()
                    ExtensionImportState.Success(ext.name, deckId)
                },
                onFailure = { err ->
                    ExtensionImportState.Error(err.localizedMessage ?: "Failed to import extension ZIP.")
                }
            )
        }
    }

    fun clearImportState() {
        _importState.value = ExtensionImportState.Idle
    }

    fun toggleExtension(deckId: DeckId, extId: String, enabled: Boolean) {
        extensionManager.toggleExtension(deckId, extId, enabled)
        controllerFor(deckId).reinjectActiveExtensions()
    }

    fun deleteExtension(deckId: DeckId, extId: String) {
        extensionManager.deleteExtension(deckId, extId)
        controllerFor(deckId).reinjectActiveExtensions()
    }

    fun openExtensionPopup(ext: InstalledExtension) {
        _activePopupExtension.value = ext
    }

    fun closeExtensionPopup() {
        _activePopupExtension.value = null
    }

    fun inspectExtension(ext: InstalledExtension?) {
        _inspectedExtension.value = ext
    }

    override fun onCleared() {
        super.onCleared()
        deckAController.destroy()
        deckBController.destroy()
        audioEngine.release()
    }
}
