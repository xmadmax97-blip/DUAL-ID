package com.example.model

enum class DeckId(val shortLabel: String, val displayName: String, val storageKey: String) {
    A("A", "Deck A", "browser_a"),
    B("B", "Deck B", "browser_b")
}

enum class SplitLayoutMode {
    SPLIT,
    FULL_A,
    FULL_B
}

enum class AppDestination {
    BROWSERS,
    AUDIO,
    EXTENSIONS
}

data class AudioInputDeviceInfo(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val isHeadsetOrExternal: Boolean
)

data class DeckBusState(
    val deckId: DeckId,
    val micGain: Float = 2.0f,         // 0.0f .. 3.0f (0% .. 300%, default 2x loud)
    val micMuted: Boolean = false,
    val micNoiseGate: Boolean = false,
    val outputVolume: Float = 2.0f,    // 0.0f .. 2.0f (0% .. 200%, default 2x loud)
    val outputMuted: Boolean = false,
    val micLevel: Float = 0f,          // live RMS normalized 0..1
    val webMicActive: Boolean = false  // true when page called getUserMedia({audio:true})
)

data class AudioEngineState(
    val hasMicPermission: Boolean = false,
    val isRunning: Boolean = false,
    val noDuckLockActive: Boolean = true,
    val shoutBoostEnabled: Boolean = true,
    val isShouting: Boolean = false,
    val shoutMultiplier: Float = 1.0f,
    val audioModeLabel: String = "MODE_NORMAL (Full Stereo)",
    val sampleRateHz: Int = 48000,
    val rawMicLevel: Float = 0f,
    val rawPeakDb: Float = -60f,
    val waveform: List<Float> = List(32) { 0f },
    val availableInputs: List<AudioInputDeviceInfo> = emptyList(),
    val selectedDeviceId: Int? = null, // null = Auto (prefer headset/external)
    val activeInputLabel: String = "Auto (Headset Preferred)",
    val errorMessage: String? = null
)

data class ContentScriptSpec(
    val matches: List<String>,
    val excludeMatches: List<String> = emptyList(),
    val jsFiles: List<String> = emptyList(),
    val cssFiles: List<String> = emptyList(),
    val runAt: String = "document_idle",
    val allFrames: Boolean = false
)

enum class ExtensionCompatLevel(val label: String) {
    FULL_SCRIPT("Scripts Ready"),
    POPUP_READY("Popup + Scripts"),
    LIMITED_BG("Scripts (No SW)")
}

data class InstalledExtension(
    val id: String,
    val deckId: DeckId,
    val name: String,
    val version: String,
    val manifestVersion: Int,
    val description: String,
    val enabled: Boolean,
    val installDirPath: String,
    val iconRelativePath: String?,
    val popupRelativePath: String?,
    val backgroundScript: String?,
    val permissions: List<String>,
    val hostPermissions: List<String>,
    val contentScripts: List<ContentScriptSpec>,
    val compatLevel: ExtensionCompatLevel,
    val installedAtMs: Long,
    val sizeBytes: Long
) {
    val scriptCount: Int
        get() = contentScripts.sumOf { it.jsFiles.size + it.cssFiles.size }
}

data class BrowserDeckState(
    val deckId: DeckId,
    val currentUrl: String = "",
    val addressInput: String = "",
    val pageTitle: String = if (deckId == DeckId.A) "Deck A Start" else "Deck B Start",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isSecure: Boolean = false,
    val injectedExtCount: Int = 0,
    val showStartPage: Boolean = true
)

sealed interface ExtensionImportState {
    data object Idle : ExtensionImportState
    data object Importing : ExtensionImportState
    data class Success(val extensionName: String, val deckId: DeckId) : ExtensionImportState
    data class Error(val message: String) : ExtensionImportState
}

data class QuickBookmark(
    val title: String,
    val subtitle: String,
    val url: String
)
