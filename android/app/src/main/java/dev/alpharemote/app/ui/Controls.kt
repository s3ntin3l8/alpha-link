package dev.alpharemote.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import dev.alpharemote.app.ui.theme.PlexMono
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SteppedSlider(
    label: String,
    value: String,
    options: List<String>,
    enabled: Boolean,
    onCommit: (String) -> Unit,
) {
    if (options.isEmpty()) return
    val selected = options.indexOf(value).coerceAtLeast(0)
    var draft by remember(value, options) { mutableFloatStateOf(selected.toFloat()) }
    var touched by remember(value, options) { mutableStateOf(false) }
    val index = draft.roundToInt().coerceIn(0, options.lastIndex)
    val shown = options.getOrElse(index) { value }
    val tick = rememberStepTicker(selected)
    LaunchedEffect(shown, touched, enabled) {
        if (!touched || !enabled || shown == value) return@LaunchedEffect
        delay(160)
        if (shown != value) onCommit(shown)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shown, fontFamily = PlexMono, style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = draft.coerceIn(0f, options.lastIndex.coerceAtLeast(1).toFloat()),
            onValueChange = {
                touched = true
                val next = it.roundToInt().coerceIn(0, options.lastIndex)
                tick(next)
                draft = next.toFloat()
            },
            onValueChangeFinished = {
                touched = false
                val next = options[draft.roundToInt().coerceIn(0, options.lastIndex)]
                if (next != value) onCommit(next)
            },
            valueRange = 0f..options.lastIndex.coerceAtLeast(1).toFloat(),
            steps = (options.size - 2).coerceAtLeast(0),
            enabled = enabled && options.size > 1,
        )
    }
}

@Composable
fun IntSlider(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    enabled: Boolean,
    valueLabel: String = value.toString(),
    onCommit: (Int) -> Unit,
) {
    if (max <= min) return
    var draft by remember(value, min, max) { mutableFloatStateOf(value.toFloat()) }
    var touched by remember(value, min, max) { mutableStateOf(false) }
    val shown = draft.roundToInt().coerceIn(min, max)
    val tick = rememberStepTicker(value)
    LaunchedEffect(shown, touched, enabled) {
        if (!touched || !enabled || shown == value) return@LaunchedEffect
        delay(160)
        if (shown != value) onCommit(shown)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                if (shown == value) valueLabel else if (shown > 0) "+$shown" else shown.toString(),
                fontFamily = PlexMono,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Slider(
            value = draft.coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = {
                touched = true
                val next = it.roundToInt().coerceIn(min, max)
                tick(next)
                draft = next.toFloat()
            },
            onValueChangeFinished = {
                touched = false
                val next = draft.roundToInt().coerceIn(min, max)
                if (next != value) onCommit(next)
            },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min - 1).coerceAtLeast(0),
            enabled = enabled,
        )
    }
}

@Composable
fun KelvinSlider(
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) {
    if (max <= min) return
    val safeStep = step.coerceAtLeast(1)
    var draft by remember(value, min, max, safeStep) { mutableFloatStateOf(value.toFloat()) }
    var touched by remember(value, min, max, safeStep) { mutableStateOf(false) }
    val shown = ((draft.roundToInt() - min + safeStep / 2) / safeStep * safeStep + min).coerceIn(min, max)
    val tick = rememberStepTicker(value)
    LaunchedEffect(shown, touched, enabled) {
        if (!touched || !enabled || shown == value) return@LaunchedEffect
        delay(160)
        if (shown != value) onCommit(shown)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Color temperature", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${shown}K", fontFamily = PlexMono, style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = draft.coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = {
                touched = true
                draft = it
                tick(((it.roundToInt() - min + safeStep / 2) / safeStep * safeStep + min).coerceIn(min, max))
            },
            onValueChangeFinished = {
                touched = false
                val next = ((draft.roundToInt() - min + safeStep / 2) / safeStep * safeStep + min).coerceIn(min, max)
                if (next != value) onCommit(next)
            },
            valueRange = min.toFloat()..max.toFloat(),
            steps = ((max - min) / safeStep - 1).coerceAtLeast(0),
            enabled = enabled,
        )
    }
}

@Composable
fun ChoiceRow(
    label: String,
    value: String,
    options: List<String>,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    if (options.isEmpty()) return
    val haptics = LocalView.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == value,
                    onClick = {
                        if (enabled && option != value) {
                            haptics.touchTick()
                            onSelect(option)
                        }
                    },
                    enabled = enabled,
                    label = { Text(option) },
                )
            }
        }
    }
}
