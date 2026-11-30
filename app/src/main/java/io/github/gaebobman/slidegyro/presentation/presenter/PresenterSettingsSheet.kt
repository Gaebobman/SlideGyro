package io.github.gaebobman.slidegyro.presentation.presenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.gaebobman.slidegyro.domain.motion.BeamAxis
import io.github.gaebobman.slidegyro.domain.motion.PointerMapping
import io.github.gaebobman.slidegyro.infrastructure.persistence.PresenterSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresenterSettingsSheet(
    settings: PresenterSettings,
    viewModel: PresenterViewModel,
    diagnostics: String,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Pointer", style = MaterialTheme.typography.titleLarge)
            Text("Beam comes out of", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.beamAxis == BeamAxis.TOP_EDGE,
                    onClick = { viewModel.setBeamAxis(BeamAxis.TOP_EDGE) },
                    label = { Text("Top edge") }
                )
                FilterChip(
                    selected = settings.beamAxis == BeamAxis.BACK,
                    onClick = { viewModel.setBeamAxis(BeamAxis.BACK) },
                    label = { Text("Back (camera)") }
                )
            }
            Text("Feel", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.pointerMapping == PointerMapping.DIRECT,
                    onClick = { viewModel.setPointerMapping(PointerMapping.DIRECT) },
                    label = { Text("Direct") }
                )
                FilterChip(
                    selected = settings.pointerMapping == PointerMapping.ACCELERATED,
                    onClick = { viewModel.setPointerMapping(PointerMapping.ACCELERATED) },
                    label = { Text("Accelerated") }
                )
            }
            Text(
                if (settings.pointerMapping == PointerMapping.DIRECT)
                    "The pointer moves exactly as far as you turn the phone while holding."
                else "Mouse-like: slow turns are damped, fast flicks travel further.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IntSlider("Sensitivity", settings.sensitivity, 1..20, { "$it (${it * 5} px/°)" }, viewModel::setSensitivity)
            IntSlider("Smoothing", settings.smoothingPercent, 0..90, { "$it %" }, viewModel::setSmoothing)
            if (settings.pointerMapping == PointerMapping.ACCELERATED) {
                IntSlider("Dead zone", settings.deadZoneTenthsDeg, 0..50, { "%.1f °/s".format(it / 10f) }, viewModel::setDeadZone)
                IntSlider("Acceleration", settings.accelerationPercent, 0..100, { "$it %" }, viewModel::setAcceleration)
            }
            SwitchRow("Invert X axis", settings.invertX, viewModel::setInvertX)
            SwitchRow("Invert Y axis", settings.invertY, viewModel::setInvertY)

            Text("HID motion report rate", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PresenterSettings.REPORT_RATES.forEach { hz ->
                    FilterChip(
                        selected = settings.reportRateHz == hz,
                        onClick = { viewModel.setReportRate(hz) },
                        label = { Text("$hz Hz") }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Session", style = MaterialTheme.typography.titleLarge)
            SwitchRow("Volume keys: hold Down for laser, Up for next", settings.volumeKeys, viewModel::setVolumeKeys)
            SwitchRow("Haptic feedback", settings.haptics, viewModel::setHaptics)
            SwitchRow("Keep screen awake on presenter", settings.keepScreenAwake, viewModel::setKeepScreenAwake)
            SwitchRow("Lock portrait orientation", settings.portraitLock, viewModel::setPortraitLock)
            Spacer(Modifier.height(8.dp))
            Text(diagnostics, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun IntSlider(
    label: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    onCommit: (Int) -> Unit
) {
    // Local state while dragging; persist once on release (avoids a DataStore write per frame).
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text(format(local.toInt()), style = MaterialTheme.typography.bodySmall)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onCommit(local.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0)
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
