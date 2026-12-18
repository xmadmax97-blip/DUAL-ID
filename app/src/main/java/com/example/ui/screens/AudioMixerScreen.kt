package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioEngineState
import com.example.model.DeckBusState
import com.example.model.DeckId
import com.example.ui.components.DeckBadge
import com.example.ui.components.LiveSignalDot
import com.example.ui.components.MicWaveformCanvas
import com.example.ui.components.SegmentedVuMeter
import com.example.ui.components.deckAccent
import com.example.ui.components.deckAccentContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckBAmberContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import kotlin.math.roundToInt

@Composable
fun AudioMixerScreen(
    audioState: AudioEngineState,
    busA: DeckBusState,
    busB: DeckBusState,
    onRequestMicPermission: () -> Unit,
    onToggleEngine: () -> Unit,
    onToggleNoDuck: (Boolean) -> Unit,
    onToggleShoutBoost: (Boolean) -> Unit,
    onSelectInputDevice: (Int?) -> Unit,
    onMicGainChange: (DeckId, Float) -> Unit,
    onToggleMicMute: (DeckId) -> Unit,
    onToggleNoiseGate: (DeckId) -> Unit,
    onOutputVolumeChange: (DeckId, Float) -> Unit,
    onToggleOutputMute: (DeckId) -> Unit,
    onBoostBoth2x: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Single-Mic Audio Router",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "One headphone mic split cleanly to Deck A & Deck B",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (audioState.isRunning) SignalEmeraldContainer else SlateElevated,
                    modifier = Modifier.border(
                        1.dp,
                        if (audioState.isRunning) SignalEmerald.copy(alpha = 0.5f) else HairlineBorder,
                        RoundedCornerShape(10.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiveSignalDot(isActive = audioState.isRunning, activeColor = SignalEmerald)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (audioState.isRunning) "LIVE" else "IDLE",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (audioState.isRunning) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Permission CTA card when RECORD_AUDIO is not granted
            if (!audioState.hasMicPermission) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SlateSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.HeadsetMic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.mic_permission_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = stringResource(R.string.mic_permission_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onRequestMicPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = ObsidianBase
                            ),
                            modifier = Modifier.testTag("grant_mic_button")
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.grant_mic))
                        }
                    }
                }
            }

            // Master Hardware Mic Waveform Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SlateSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HairlineBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = SignalEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = audioState.activeInputLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${audioState.rawPeakDb.roundToInt()} dB · ${audioState.sampleRateHz / 1000} kHz",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    MicWaveformCanvas(
                        waveform = audioState.waveform,
                        isRunning = audioState.isRunning,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianBase)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (!audioState.hasMicPermission) {
                                    onRequestMicPermission()
                                } else {
                                    onToggleEngine()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (audioState.isRunning) SignalCrimsonContainer else SignalEmeraldContainer,
                                contentColor = if (audioState.isRunning) SignalCrimson else SignalEmerald
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("toggle_engine_button")
                        ) {
                            Icon(
                                imageVector = if (audioState.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (audioState.isRunning) {
                                    stringResource(R.string.stop_splitter)
                                } else {
                                    stringResource(R.string.start_splitter)
                                }
                            )
                        }
                        OutlinedButton(
                            onClick = onBoostBoth2x,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("boost_both_2x_button")
                        ) {
                            Text(
                                text = "2x Both",
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    audioState.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = SignalCrimson
                        )
                    }
                }
            }

            // No-Duck Lock Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SlateSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (audioState.noDuckLockActive) SignalEmerald.copy(alpha = 0.45f) else HairlineBorder,
                        RoundedCornerShape(16.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (audioState.noDuckLockActive) SignalEmeraldContainer else SlateElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (audioState.noDuckLockActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.no_duck_active),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.no_duck_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = audioState.noDuckLockActive,
                        onCheckedChange = onToggleNoDuck,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBase,
                            checkedTrackColor = SignalEmerald
                        ),
                        modifier = Modifier.testTag("no_duck_switch")
                    )
                }
            }

            // Shout Turbo 2x Card (Auto Double-Loud on loud voice/shout, synced to both browsers)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (audioState.isShouting) DeckBAmberContainer else SlateSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        when {
                            audioState.isShouting -> DeckBAmber
                            audioState.shoutBoostEnabled -> DeckBAmber.copy(alpha = 0.45f)
                            else -> HairlineBorder
                        },
                        RoundedCornerShape(16.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (audioState.shoutBoostEnabled) DeckBAmberContainer else SlateElevated
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = if (audioState.shoutBoostEnabled) DeckBAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.shout_boost_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (audioState.isShouting) DeckBAmber else MaterialTheme.colorScheme.onSurface
                                )
                                if (audioState.isShouting) {
                                    Text(
                                        text = "${String.format(java.util.Locale.US, "%.1f", audioState.shoutMultiplier)}x LIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = DeckBAmber,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.shout_boost_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = audioState.shoutBoostEnabled,
                        onCheckedChange = onToggleShoutBoost,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianBase,
                            checkedTrackColor = DeckBAmber
                        ),
                        modifier = Modifier.testTag("shout_boost_switch")
                    )
                }
            }

            // Input Source Selector
            if (audioState.availableInputs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.input_device_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = audioState.selectedDeviceId == null,
                            onClick = { onSelectInputDevice(null) },
                            label = {
                                Text(
                                    text = "Auto Headset",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalEmeraldContainer,
                                selectedLabelColor = SignalEmerald
                            ),
                            modifier = Modifier.testTag("input_device_auto")
                        )
                    }
                    audioState.availableInputs.forEach { dev ->
                        val isSelected = audioState.selectedDeviceId == dev.id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) SignalEmeraldContainer else SlateSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (isSelected) SignalEmerald.copy(alpha = 0.5f) else HairlineBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectInputDevice(dev.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (dev.isHeadsetOrExternal) Icons.Rounded.HeadsetMic else Icons.Rounded.Mic,
                                        contentDescription = null,
                                        tint = if (isSelected) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = dev.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSelected) SignalEmerald else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (dev.isHeadsetOrExternal) {
                                    Text(
                                        text = "HEADSET",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SignalEmerald
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Independent Bus Strips (side-by-side on wider screens, stacked on phones)
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DeckBusStripCard(
                            bus = busA,
                            onMicGainChange = { onMicGainChange(DeckId.A, it) },
                            onToggleMicMute = { onToggleMicMute(DeckId.A) },
                            onToggleNoiseGate = { onToggleNoiseGate(DeckId.A) },
                            onOutputVolumeChange = { onOutputVolumeChange(DeckId.A, it) },
                            onToggleOutputMute = { onToggleOutputMute(DeckId.A) },
                            modifier = Modifier.weight(1f)
                        )
                        DeckBusStripCard(
                            bus = busB,
                            onMicGainChange = { onMicGainChange(DeckId.B, it) },
                            onToggleMicMute = { onToggleMicMute(DeckId.B) },
                            onToggleNoiseGate = { onToggleNoiseGate(DeckId.B) },
                            onOutputVolumeChange = { onOutputVolumeChange(DeckId.B, it) },
                            onToggleOutputMute = { onToggleOutputMute(DeckId.B) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeckBusStripCard(
                            bus = busA,
                            onMicGainChange = { onMicGainChange(DeckId.A, it) },
                            onToggleMicMute = { onToggleMicMute(DeckId.A) },
                            onToggleNoiseGate = { onToggleNoiseGate(DeckId.A) },
                            onOutputVolumeChange = { onOutputVolumeChange(DeckId.A, it) },
                            onToggleOutputMute = { onToggleOutputMute(DeckId.A) }
                        )
                        DeckBusStripCard(
                            bus = busB,
                            onMicGainChange = { onMicGainChange(DeckId.B, it) },
                            onToggleMicMute = { onToggleMicMute(DeckId.B) },
                            onToggleNoiseGate = { onToggleNoiseGate(DeckId.B) },
                            onOutputVolumeChange = { onOutputVolumeChange(DeckId.B, it) },
                            onToggleOutputMute = { onToggleOutputMute(DeckId.B) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DeckBusStripCard(
    bus: DeckBusState,
    onMicGainChange: (Float) -> Unit,
    onToggleMicMute: () -> Unit,
    onToggleNoiseGate: () -> Unit,
    onOutputVolumeChange: (Float) -> Unit,
    onToggleOutputMute: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = deckAccent(bus.deckId)
    val accentContainer = deckAccentContainer(bus.deckId)
    val tag = if (bus.deckId == DeckId.A) "bus_a" else "bus_b"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SlateSurface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeckBadge(deckId = bus.deckId)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Browser ${bus.deckId.shortLabel} Input",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (bus.webMicActive) "Site using mic stream" else "Ready for getUserMedia",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (bus.webMicActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (bus.webMicActive) SignalEmeraldContainer else accentContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (bus.webMicActive) "ON AIR" else "ARMED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (bus.webMicActive) SignalEmerald else accent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            SegmentedVuMeter(
                level = bus.micLevel,
                accentColor = accent,
                isMuted = bus.micMuted,
                segments = 18,
                modifier = Modifier.fillMaxWidth()
            )

            // Mic Gain Slider (0..300%, default 2x)
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Mic Gain (Boost)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(bus.micGain * 100).roundToInt()}%${if (bus.micGain >= 1.95f) " · 2x+" else ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                }
                Slider(
                    value = bus.micGain,
                    onValueChange = onMicGainChange,
                    valueRange = 0f..3f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = SlateElevated
                    ),
                    modifier = Modifier.testTag("${tag}_mic_gain_slider")
                )
            }

            // Output Volume Slider (0..200%, default 2x)
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Browser Output Boost",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${(bus.outputVolume * 100).roundToInt()}%${if (bus.outputVolume >= 1.95f) " · 2x" else ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (bus.outputVolume > 1.05f) SignalEmerald else MaterialTheme.colorScheme.onSurface
                    )
                }
                Slider(
                    value = bus.outputVolume,
                    onValueChange = onOutputVolumeChange,
                    valueRange = 0f..2f,
                    colors = SliderDefaults.colors(
                        thumbColor = SignalEmerald,
                        activeTrackColor = SignalEmerald,
                        inactiveTrackColor = SlateElevated
                    ),
                    modifier = Modifier.testTag("${tag}_output_vol_slider")
                )
            }

            // Quick toggles row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleMicMute,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${tag}_mic_mute_toggle")
                ) {
                    Icon(
                        imageVector = if (bus.micMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (bus.micMuted) SignalCrimson else SignalEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (bus.micMuted) "Muted" else "Mic Live",
                        color = if (bus.micMuted) SignalCrimson else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onToggleOutputMute,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("${tag}_out_mute_toggle")
                ) {
                    Icon(
                        imageVector = if (bus.outputMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = if (bus.outputMuted) SignalCrimson else accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (bus.outputMuted) "Out Off" else "Sound On",
                        color = if (bus.outputMuted) SignalCrimson else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            // Noise gate toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Noise Gate",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Suppress faint background hiss on Bus ${bus.deckId.shortLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = bus.micNoiseGate,
                    onCheckedChange = { onToggleNoiseGate() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBase,
                        checkedTrackColor = accent
                    ),
                    modifier = Modifier.testTag("${tag}_noise_gate_switch")
                )
            }
        }
    }
}
