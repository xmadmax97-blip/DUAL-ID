package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.WebAsset
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.WebAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AppDestination
import com.example.model.DeckId
import com.example.model.SplitLayoutMode
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import com.example.viewmodel.DualDeckViewModel

@Composable
fun DualDeckApp(
    viewModel: DualDeckViewModel
) {
    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val layoutMode by viewModel.layoutMode.collectAsStateWithLifecycle()
    val splitRatio by viewModel.splitRatio.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val busA by viewModel.busA.collectAsStateWithLifecycle()
    val busB by viewModel.busB.collectAsStateWithLifecycle()
    val deckAState by viewModel.deckAState.collectAsStateWithLifecycle()
    val deckBState by viewModel.deckBState.collectAsStateWithLifecycle()
    val extensionsA by viewModel.extensionsA.collectAsStateWithLifecycle()
    val extensionsB by viewModel.extensionsB.collectAsStateWithLifecycle()
    val selectedExtDeck by viewModel.selectedExtensionDeck.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val activePopup by viewModel.activePopupExtension.collectAsStateWithLifecycle()
    val inspectedExt by viewModel.inspectedExtension.collectAsStateWithLifecycle()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.audioEngine.onPermissionChanged(granted)
    }

    // Start the single-mic engine automatically once permission is already granted
    LaunchedEffect(audioState.hasMicPermission) {
        if (audioState.hasMicPermission && !audioState.isRunning) {
            viewModel.audioEngine.startEngine()
        }
    }

    // Handle back navigation smoothly across tabs & split expansion
    BackHandler(enabled = destination != AppDestination.BROWSERS || layoutMode != SplitLayoutMode.SPLIT) {
        when {
            destination != AppDestination.BROWSERS -> viewModel.setDestination(AppDestination.BROWSERS)
            layoutMode != SplitLayoutMode.SPLIT -> viewModel.setLayoutMode(SplitLayoutMode.SPLIT)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBase,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = SlateSurface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets.navigationBars,
                modifier = Modifier
                    .border(width = 0.5.dp, color = HairlineBorder)
            ) {
                NavigationBarItem(
                    selected = destination == AppDestination.BROWSERS,
                    onClick = { viewModel.setDestination(AppDestination.BROWSERS) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.BROWSERS) Icons.Rounded.WebAsset else Icons.Outlined.WebAsset,
                            contentDescription = stringResource(R.string.nav_browsers)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_browsers)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DeckACyan,
                        selectedTextColor = DeckACyan,
                        indicatorColor = DeckACyanContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("nav_browsers")
                )
                NavigationBarItem(
                    selected = destination == AppDestination.AUDIO,
                    onClick = { viewModel.setDestination(AppDestination.AUDIO) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.AUDIO) Icons.Rounded.GraphicEq else Icons.Outlined.GraphicEq,
                            contentDescription = stringResource(R.string.nav_audio)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_audio)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SignalEmerald,
                        selectedTextColor = SignalEmerald,
                        indicatorColor = SignalEmerald.copy(alpha = 0.16f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("nav_audio")
                )
                NavigationBarItem(
                    selected = destination == AppDestination.EXTENSIONS,
                    onClick = { viewModel.setDestination(AppDestination.EXTENSIONS) },
                    icon = {
                        Icon(
                            imageVector = if (destination == AppDestination.EXTENSIONS) Icons.Rounded.Extension else Icons.Outlined.Extension,
                            contentDescription = stringResource(R.string.nav_extensions)
                        )
                    },
                    label = { Text(stringResource(R.string.nav_extensions)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = DeckBAmber,
                        selectedTextColor = DeckBAmber,
                        indicatorColor = DeckBAmber.copy(alpha = 0.16f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag("nav_extensions")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Dual Browsers workspace stays permanently mounted so audio & mic streams never drop
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (destination == AppDestination.BROWSERS) 1f else 0f)
            ) {
                val isWide = maxWidth >= 720.dp
                val density = LocalDensity.current
                val totalMainPx = with(density) { (if (isWide) maxWidth else maxHeight).toPx() }.coerceAtLeast(1f)

                val paneA: @Composable (Modifier) -> Unit = { mod ->
                    BrowserDeckPane(
                        controller = viewModel.deckAController,
                        deckState = deckAState,
                        busState = busA,
                        installedExtCount = extensionsA.count { it.enabled },
                        isExpanded = layoutMode == SplitLayoutMode.FULL_A,
                        bookmarks = viewModel.quickBookmarks,
                        onToggleExpand = {
                            viewModel.setLayoutMode(
                                if (layoutMode == SplitLayoutMode.FULL_A) SplitLayoutMode.SPLIT else SplitLayoutMode.FULL_A
                            )
                        },
                        onOpenExtensions = { viewModel.openExtensionsForDeck(DeckId.A) },
                        onToggleMicMute = { viewModel.toggleMicMute(DeckId.A) },
                        onToggleOutputMute = { viewModel.toggleOutputMute(DeckId.A) },
                        modifier = mod
                    )
                }

                val paneB: @Composable (Modifier) -> Unit = { mod ->
                    BrowserDeckPane(
                        controller = viewModel.deckBController,
                        deckState = deckBState,
                        busState = busB,
                        installedExtCount = extensionsB.count { it.enabled },
                        isExpanded = layoutMode == SplitLayoutMode.FULL_B,
                        bookmarks = viewModel.quickBookmarks,
                        onToggleExpand = {
                            viewModel.setLayoutMode(
                                if (layoutMode == SplitLayoutMode.FULL_B) SplitLayoutMode.SPLIT else SplitLayoutMode.FULL_B
                            )
                        },
                        onOpenExtensions = { viewModel.openExtensionsForDeck(DeckId.B) },
                        onToggleMicMute = { viewModel.toggleMicMute(DeckId.B) },
                        onToggleOutputMute = { viewModel.toggleOutputMute(DeckId.B) },
                        modifier = mod
                    )
                }

                when {
                    layoutMode == SplitLayoutMode.FULL_A -> {
                        paneA(Modifier.fillMaxSize())
                    }
                    layoutMode == SplitLayoutMode.FULL_B -> {
                        paneB(Modifier.fillMaxSize())
                    }
                    isWide -> {
                        Row(modifier = Modifier.fillMaxSize()) {
                            paneA(Modifier.weight(splitRatio).fillMaxHeight())
                            // Vertical draggable splitter
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .fillMaxHeight()
                                    .background(SlateElevated)
                                    .border(0.5.dp, HairlineBorder)
                                    .pointerInput(totalMainPx) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            viewModel.updateSplitRatio(dragAmount.x / totalMainPx)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                )
                            }
                            paneB(Modifier.weight(1f - splitRatio).fillMaxHeight())
                        }
                    }
                    else -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            paneA(Modifier.weight(splitRatio).fillMaxWidth())

                            // Draggable horizontal studio divider console
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .background(SlateElevated)
                                    .border(0.5.dp, HairlineBorder)
                                    .pointerInput(totalMainPx) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            viewModel.updateSplitRatio(dragAmount.y / totalMainPx)
                                        }
                                    }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = if (audioState.noDuckLockActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (audioState.noDuckLockActive) "NO-DUCK" else "STANDARD",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (audioState.noDuckLockActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag to resize browsers",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val both2x = busA.outputVolume >= 1.95f && busB.outputVolume >= 1.95f
                                    Text(
                                        text = when {
                                            audioState.isShouting -> "SHOUT 2x LIVE"
                                            audioState.isRunning && both2x -> "MIC 1→2 · 2x"
                                            audioState.isRunning -> "MIC 1→2"
                                            both2x -> "OUT 2x"
                                            else -> "MIC IDLE"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            audioState.isShouting -> DeckBAmber
                                            audioState.isRunning || both2x -> DeckACyan
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    IconButton(
                                        onClick = { viewModel.cycleLayoutMode() },
                                        modifier = Modifier.testTag("divider_cycle_layout")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ViewAgenda,
                                            contentDescription = stringResource(R.string.cd_layout_mode),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            paneB(Modifier.weight(1f - splitRatio).fillMaxWidth())
                        }
                    }
                }
            }

            // Secondary screens overlaid so WebViews stay live underneath
            if (destination == AppDestination.AUDIO) {
                AudioMixerScreen(
                    audioState = audioState,
                    busA = busA,
                    busB = busB,
                    onRequestMicPermission = {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onToggleEngine = {
                        if (audioState.isRunning) viewModel.audioEngine.stopEngine()
                        else viewModel.audioEngine.startEngine()
                    },
                    onToggleNoDuck = { enabled -> viewModel.audioEngine.setNoDuckLock(enabled) },
                    onToggleShoutBoost = { enabled -> viewModel.audioEngine.setShoutBoostEnabled(enabled) },
                    onSelectInputDevice = { devId -> viewModel.audioEngine.selectInputDevice(devId) },
                    onMicGainChange = { deck, gain -> viewModel.setMicGain(deck, gain) },
                    onToggleMicMute = { deck -> viewModel.toggleMicMute(deck) },
                    onToggleNoiseGate = { deck -> viewModel.toggleNoiseGate(deck) },
                    onOutputVolumeChange = { deck, vol -> viewModel.setOutputVolume(deck, vol) },
                    onToggleOutputMute = { deck -> viewModel.toggleOutputMute(deck) },
                    onBoostBoth2x = { viewModel.boostBoth2x() }
                )
            }

            if (destination == AppDestination.EXTENSIONS) {
                ExtensionsScreen(
                    selectedDeck = selectedExtDeck,
                    extensionsA = extensionsA,
                    extensionsB = extensionsB,
                    importState = importState,
                    extensionManager = viewModel.extensionManager,
                    activePopup = activePopup,
                    inspectedExt = inspectedExt,
                    onSelectDeck = { viewModel.selectExtensionDeck(it) },
                    onImportZip = { deck, uri -> viewModel.importExtensionZip(deck, uri) },
                    onClearImportState = { viewModel.clearImportState() },
                    onToggleExtension = { deck, id, enabled -> viewModel.toggleExtension(deck, id, enabled) },
                    onDeleteExtension = { deck, id -> viewModel.deleteExtension(deck, id) },
                    onOpenPopup = { viewModel.openExtensionPopup(it) },
                    onClosePopup = { viewModel.closeExtensionPopup() },
                    onInspect = { viewModel.inspectExtension(it) }
                )
            }
        }
    }
}
