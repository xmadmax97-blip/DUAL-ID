package com.example.ui.screens

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.DeckWebViewController
import com.example.model.BrowserDeckState
import com.example.model.DeckBusState
import com.example.model.DeckId
import com.example.model.QuickBookmark
import com.example.ui.components.DeckBadge
import com.example.ui.components.LiveSignalDot
import com.example.ui.components.SegmentedVuMeter
import com.example.ui.components.deckAccent
import com.example.ui.components.deckAccentContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface

@Composable
fun BrowserDeckPane(
    controller: DeckWebViewController,
    deckState: BrowserDeckState,
    busStateFlow: StateFlow<DeckBusState>,
    installedExtCount: Int,
    isExpanded: Boolean,
    bookmarks: List<QuickBookmark>,
    onToggleExpand: () -> Unit,
    onOpenExtensions: () -> Unit,
    onToggleMicMute: () -> Unit,
    onToggleOutputMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = deckAccent(deckState.deckId)
    val accentContainer = deckAccentContainer(deckState.deckId)
    val focusManager = LocalFocusManager.current
    val tagPrefix = if (deckState.deckId == DeckId.A) "deck_a" else "deck_b"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBase)
    ) {
        // Quetta-style sleek top address & control bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { controller.goBack() },
                modifier = Modifier.testTag("${tagPrefix}_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = if (deckState.canGoBack || !deckState.showStartPage) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(20.dp)
                )
            }

            // Address / Search pill
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateElevated)
                    .border(
                        width = 1.dp,
                        color = if (deckState.isLoading) accent.copy(alpha = 0.7f) else HairlineBorder,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DeckBadge(deckId = deckState.deckId)
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = if (deckState.isSecure && !deckState.showStartPage) {
                        Icons.Outlined.Lock
                    } else {
                        Icons.Rounded.Search
                    },
                    contentDescription = null,
                    tint = if (deckState.isSecure && !deckState.showStartPage) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                BasicTextField(
                    value = deckState.addressInput,
                    onValueChange = { controller.updateAddressInput(it) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            focusManager.clearFocus()
                            controller.loadUrl(deckState.addressInput)
                        }
                    ),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (deckState.addressInput.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.url_placeholder),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${tagPrefix}_url_input")
                )
                if (deckState.injectedExtCount > 0 && !deckState.showStartPage) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accentContainer)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${deckState.injectedExtCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            IconButton(
                onClick = { controller.reload() },
                modifier = Modifier.testTag("${tagPrefix}_reload_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.cd_reload),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onOpenExtensions,
                modifier = Modifier.testTag("${tagPrefix}_ext_btn")
            ) {
                Box {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = stringResource(R.string.cd_extensions),
                        tint = if (installedExtCount > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    if (installedExtCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(accent)
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleExpand,
                modifier = Modifier.testTag("${tagPrefix}_expand_btn")
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                    contentDescription = stringResource(R.string.cd_layout_mode),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Loading bar
        AnimatedVisibility(visible = deckState.isLoading) {
            LinearProgressIndicator(
                progress = { (deckState.progress / 100f).coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = accent,
                trackColor = SlateSurface
            )
        }

        // Compact audio & browser action strip (scoped collection avoids recomposing WebView)
        val busState by busStateFlow.collectAsStateWithLifecycle()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurface.copy(alpha = 0.72f))
                .border(width = 0.5.dp, color = HairlineBorder)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                LiveSignalDot(
                    isActive = !busState.micMuted && (busState.webMicActive || busState.micLevel > 0.05f),
                    activeColor = if (busState.webMicActive) SignalEmerald else accent
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "BUS ${deckState.deckId.shortLabel} ${(busState.micGain * 100).toInt()}% · OUT ${(busState.outputVolume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (busState.micMuted || busState.outputMuted) SignalCrimson else accent,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(8.dp))
                SegmentedVuMeter(
                    level = busState.micLevel,
                    accentColor = accent,
                    isMuted = busState.micMuted,
                    segments = 10,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { controller.goHome() },
                    modifier = Modifier.testTag("${tagPrefix}_home_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = stringResource(R.string.cd_home),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { controller.toggleDesktopMode() },
                    modifier = Modifier.testTag("${tagPrefix}_desktop_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DesktopWindows,
                        contentDescription = stringResource(R.string.cd_desktop_mode),
                        tint = if (deckState.isDesktopMode) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onToggleMicMute,
                    modifier = Modifier.testTag("${tagPrefix}_mic_mute_btn")
                ) {
                    Icon(
                        imageVector = if (busState.micMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_mute_mic),
                        tint = if (busState.micMuted) SignalCrimson else SignalEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onToggleOutputMute,
                    modifier = Modifier.testTag("${tagPrefix}_audio_mute_btn")
                ) {
                    Icon(
                        imageVector = if (busState.outputMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(R.string.cd_mute_audio),
                        tint = if (busState.outputMuted) SignalCrimson else accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Content area: persistent WebView mounted underneath start page overlay
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                factory = {
                    val wv = controller.webView
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv
                },
                modifier = Modifier.fillMaxSize()
            )

            if (deckState.showStartPage) {
                DeckStartPage(
                    deckId = deckState.deckId,
                    installedExtCount = installedExtCount,
                    busMuted = busState.micMuted,
                    bookmarks = bookmarks,
                    onSelectBookmark = { url -> controller.loadUrl(url) },
                    onOpenExtensions = onOpenExtensions
                )
            }
        }
    }
}

@Composable
private fun DeckStartPage(
    deckId: DeckId,
    installedExtCount: Int,
    busMuted: Boolean,
    bookmarks: List<QuickBookmark>,
    onSelectBookmark: (String) -> Unit,
    onOpenExtensions: () -> Unit
) {
    val accent = deckAccent(deckId)
    val accentContainer = deckAccentContainer(deckId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (deckId == DeckId.A) "Browser Deck A" else "Browser Deck B",
                    style = MaterialTheme.typography.titleMedium,
                    color = accent
                )
                Text(
                    text = "Isolated extensions · Mic Bus ${deckId.shortLabel} · No-Duck Stereo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenExtensions)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$installedExtCount ext",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                }
            }
        }

        // Quick Bookmarks grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(bookmarks) { bm ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .clickable { onSelectBookmark(bm.url) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = bm.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = bm.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (busMuted) {
            Text(
                text = "Bus ${deckId.shortLabel} mic is muted — tap mic icon above to send audio.",
                style = MaterialTheme.typography.bodySmall,
                color = SignalCrimson
            )
        }
    }
}
