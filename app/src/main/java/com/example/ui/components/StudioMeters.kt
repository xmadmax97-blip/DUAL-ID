package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DeckId
import com.example.ui.theme.DeckACyan
import com.example.ui.theme.DeckACyanContainer
import com.example.ui.theme.DeckBAmber
import com.example.ui.theme.DeckBAmberContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SlateHigh

fun deckAccent(deckId: DeckId): Color = if (deckId == DeckId.A) DeckACyan else DeckBAmber

fun deckAccentContainer(deckId: DeckId): Color =
    if (deckId == DeckId.A) DeckACyanContainer else DeckBAmberContainer

@Composable
fun DeckBadge(
    deckId: DeckId,
    isActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val accent = deckAccent(deckId)
    val bg = if (isActive) deckAccentContainer(deckId) else SlateHigh
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, if (isActive) accent.copy(alpha = 0.65f) else HairlineBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = deckId.shortLabel,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun LiveSignalDot(
    isActive: Boolean,
    activeColor: Color = SignalEmerald,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (isActive) activeColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
    )
}

@Composable
fun SegmentedVuMeter(
    level: Float,
    accentColor: Color,
    isMuted: Boolean = false,
    segments: Int = 14,
    modifier: Modifier = Modifier
) {
    val smoothLevel by animateFloatAsState(
        targetValue = if (isMuted) 0f else level.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 70),
        label = "vu_level"
    )
    Canvas(modifier = modifier.height(8.dp)) {
        val gap = 3.dp.toPx()
        val totalGap = gap * (segments - 1)
        val segWidth = ((size.width - totalGap) / segments).coerceAtLeast(2f)
        val activeCount = (smoothLevel * segments).toInt()
        for (i in 0 until segments) {
            val x = i * (segWidth + gap)
            val color = when {
                isMuted -> HairlineBorder.copy(alpha = 0.45f)
                i >= activeCount -> SlateHigh
                i >= segments - 2 -> SignalCrimson
                i >= segments - 5 -> SignalEmerald
                else -> accentColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(segWidth, size.height),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
        }
    }
}

@Composable
fun MicWaveformCanvas(
    waveform: List<Float>,
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val count = waveform.size.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val centerY = size.height / 2f
        val gradient = Brush.verticalGradient(
            colors = listOf(DeckACyan, SignalEmerald, DeckBAmber)
        )
        for (i in 0 until count) {
            val sample = if (isRunning) waveform[i].coerceIn(0.05f, 1f) else 0.06f
            val barHeight = (sample * size.height * 0.88f).coerceAtLeast(4.dp.toPx())
            val x = i * (barWidth + gap)
            val top = centerY - barHeight / 2f
            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                alpha = if (isRunning) 0.92f else 0.25f
            )
        }
    }
}
