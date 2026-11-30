package io.github.gaebobman.slidegyro.presentation.presenter

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.gaebobman.slidegyro.bluetooth.deviceName
import io.github.gaebobman.slidegyro.domain.model.LaserCommandStyle
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile
import io.github.gaebobman.slidegyro.domain.session.HostLaserState
import io.github.gaebobman.slidegyro.domain.session.MotionSourceKind
import io.github.gaebobman.slidegyro.domain.session.PresentationState
import io.github.gaebobman.slidegyro.domain.session.SessionNotice

private val LaserRed = Color(0xFFE53935)

@Composable
fun PresenterScreen(viewModel: PresenterViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val calibration by viewModel.calibration.collectAsStateWithLifecycle()

    val view = LocalView.current
    val hapticsOn by rememberUpdatedState(settings.haptics)
    val haptic: (Int) -> Unit = { if (hapticsOn) view.performHapticFeedback(it) }

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    // Lifecycle: any pause (screen off, app switch, dialog over us) ends laser/mouse tracking.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) viewModel.onHostPause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onHostPause()
        }
    }

    // Keep the screen on only while the presenter is visible (View flag, scoped to this screen).
    DisposableEffect(settings.keepScreenAwake) {
        view.keepScreenOn = settings.keepScreenAwake
        onDispose { view.keepScreenOn = false }
    }
    val activity = remember(view) { view.context.findActivity() }
    DisposableEffect(settings.portraitLock, activity) {
        activity?.requestedOrientation = if (settings.portraitLock)
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    // Disconnect alert (only on a Connected -> not connected transition).
    var wasConnected by remember { mutableStateOf(state.connected) }
    LaunchedEffect(state.connected) {
        if (wasConnected && !state.connected) {
            haptic(HapticFeedbackConstants.LONG_PRESS)
            snackbar.showSnackbar("Bluetooth host disconnected. Laser and tracking stopped.")
        }
        wasConnected = state.connected
    }

    val connected = state.connected
    val motionAvailable = state.motionSourceKind != MotionSourceKind.NONE
    // Without a motion sensor a press-and-hold laser is useless (no free finger for the
    // touchpad), so the laser button latches instead.
    val latchLaser = !motionAvailable
    val laserOn = state.presentation.isLaser
    val mouseMode = state.presentation == PresentationState.MouseTracking

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProfileSelector(
                selected = state.profile,
                enabled = !laserOn,
                onSelect = viewModel::setProfile
            )

            StatusCard(
                hostName = connection.deviceName,
                connected = connected,
                presentation = state.presentation,
                profile = state.profile,
                hostLaser = state.hostLaser,
                notice = state.notice,
                motionKind = state.motionSourceKind
            )

            LaserButton(
                enabled = connected,
                active = laserOn,
                latch = latchLaser,
                onDown = { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.laserDown() },
                onUp = { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.laserUp() },
                onCancel = { viewModel.laserCancel() }
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SlideButton(
                    label = "Previous",
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    enabled = connected,
                    modifier = Modifier.weight(1f)
                ) { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.previous() }
                SlideButton(
                    label = "Next",
                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                    enabled = connected,
                    modifier = Modifier.weight(1f)
                ) { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.next() }
            }

            if (mouseMode || latchLaser) {
                Touchpad(enabled = connected, onDelta = viewModel::onTouchDelta)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ToolButton("Mouse", Icons.Outlined.Mouse, enabled = connected && !laserOn, selected = mouseMode) {
                    viewModel.setMouseMode(!mouseMode)
                }
                ToolButton("Click", Icons.Outlined.TouchApp, enabled = connected) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.leftClick()
                }
                ToolButton("Black", Icons.Outlined.DarkMode, enabled = connected) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.blackScreen()
                }
                ToolButton(
                    "Calibrate", Icons.Outlined.CenterFocusStrong,
                    enabled = motionAvailable && !laserOn && !mouseMode
                ) { viewModel.calibrate() }
                ToolButton("Settings", Icons.Outlined.Tune, enabled = true) { showSettings = true }
            }

            if (state.profile.laserStyle == LaserCommandStyle.TOGGLE) {
                HostLaserSync(
                    enabled = connected && !laserOn && !mouseMode,
                    hostLaser = state.hostLaser,
                    onToggle = viewModel::toggleHostLaser,
                    onConfirmOff = { viewModel.confirmHostLaser(HostLaserState.AssumedOff) },
                    onConfirmOn = { viewModel.confirmHostLaser(HostLaserState.AssumedOn) }
                )
            }

            OutlinedButton(
                onClick = { confirmExit = true },
                enabled = connected && !laserOn,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Close, null)
                Spacer(Modifier.size(8.dp))
                Text("Exit presentation (Esc)…")
            }
            Spacer(Modifier.height(24.dp))
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Exit the slideshow?") },
            text = { Text("Sends Esc to the host.") },
            confirmButton = {
                TextButton(onClick = { confirmExit = false; viewModel.exitPresentation() }) { Text("Exit") }
            },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Cancel") } }
        )
    }

    when (val c = calibration) {
        CalibrationUi.Idle -> Unit
        CalibrationUi.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Calibrating") },
            text = { Text("Hold the phone still for one second…") },
            confirmButton = {}
        )
        is CalibrationUi.Done -> AlertDialog(
            onDismissRequest = viewModel::dismissCalibration,
            title = { Text(if (c.result.ok) "Calibrated" else "Calibration failed") },
            text = { Text(calibrationText(c.result)) },
            confirmButton = { TextButton(onClick = viewModel::dismissCalibration) { Text("OK") } }
        )
    }

    if (showSettings) {
        PresenterSettingsSheet(
            settings = settings,
            viewModel = viewModel,
            onDismiss = { showSettings = false }
        )
    }
}

@Composable
private fun ProfileSelector(selected: PresentationProfile, enabled: Boolean, onSelect: (PresentationProfile) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PresentationProfile.entries.forEach { p ->
            FilterChip(
                selected = p == selected,
                enabled = enabled,
                onClick = { onSelect(p) },
                label = { Text(p.label, style = MaterialTheme.typography.labelSmall, maxLines = 2) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatusCard(
    hostName: String?,
    connected: Boolean,
    presentation: PresentationState,
    profile: PresentationProfile,
    hostLaser: HostLaserState,
    notice: SessionNotice,
    motionKind: MotionSourceKind
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            if (connected) "Connected · ${hostName ?: "host"}" else "Not connected — pair or connect in the Connect tab",
            style = MaterialTheme.typography.titleSmall,
            color = if (connected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
        )
        Text("Mode: ${presentation.name}", style = MaterialTheme.typography.bodySmall)
        val laserText = when (hostLaser) {
            HostLaserState.Unknown -> "unknown"
            HostLaserState.AssumedOff -> "assumed off"
            HostLaserState.AssumedOn -> "assumed on"
        }
        if (profile.laserStyle == LaserCommandStyle.TOGGLE) {
            Text("Host laser: $laserText (cannot be read back over Bluetooth HID)", style = MaterialTheme.typography.bodySmall)
        }
        Text("Motion sensor: ${motionKind.name}", style = MaterialTheme.typography.bodySmall)
        noticeText(notice)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun noticeText(n: SessionNotice): String? = when (n) {
    SessionNotice.None -> null
    SessionNotice.NotConnected -> "Not connected to a host."
    SessionNotice.LaserStateUnknown ->
        "Host laser state unknown: the L toggle is not sent automatically. Check the screen, then use 'Laser is off/on' below."
    SessionNotice.KeySendFailed -> "A key report could not be sent. The host state may differ; nothing was retried."
    SessionNotice.MotionUnavailable -> "No motion sensor: use the touchpad to move the pointer."
}

private fun calibrationText(r: io.github.gaebobman.slidegyro.domain.motion.CalibrationResult): String = when (r.status) {
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.OK ->
        "Bias removed (${r.samples} samples). Pointer drift should be reduced."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.MOVED -> "The phone moved. Rest it on a table and try again."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.TOO_FEW_SAMPLES -> "Too few sensor samples (${r.samples})."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.MOTION_UNAVAILABLE -> "No motion sensor on this device."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.BUSY,
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.NOT_SUPPORTED_WHILE_TRACKING -> "Stop laser/mouse tracking first."
}

@Composable
private fun LaserButton(
    enabled: Boolean,
    active: Boolean,
    latch: Boolean,
    onDown: () -> Unit,
    onUp: () -> Unit,
    onCancel: () -> Unit
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant
        active -> LaserRed
        else -> LaserRed.copy(alpha = 0.18f)
    }
    val currentActive by rememberUpdatedState(active)
    Box(
        modifier = Modifier
            .size(200.dp)
            .clip(CircleShape)
            .background(bg)
            .border(3.dp, if (enabled) LaserRed else MaterialTheme.colorScheme.outline, CircleShape)
            .semantics { contentDescription = if (latch) "Laser toggle" else "Hold for laser" }
            .pointerInput(enabled, latch) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (latch) {
                        if (waitForUpOrCancellation() != null) {
                            if (currentActive) onUp() else onDown()
                        }
                    } else {
                        onDown()
                        var finished = false
                        try {
                            val up = waitForUpOrCancellation()
                            finished = true
                            if (up == null) onCancel() else onUp()
                        } finally {
                            // Gesture coroutine cancelled (recomposition, disconnect): never leave the laser on.
                            if (!finished) onCancel()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "LASER",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
            )
            Text(
                when {
                    !enabled -> "connect first"
                    latch -> if (active) "tap to stop" else "tap to start"
                    else -> if (active) "pointing…" else "press & hold"
                },
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SlideButton(label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.height(96.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, modifier = Modifier.size(32.dp))
            Text(label)
        }
    }
}

@Composable
private fun ToolButton(label: String, icon: ImageVector, enabled: Boolean, selected: Boolean = false, onClick: () -> Unit) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.outline
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent)
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    if (waitForUpOrCancellation() != null) onClick()
                }
            }
            .semantics { contentDescription = label }
            .padding(horizontal = 6.dp, vertical = 8.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun Touchpad(enabled: Boolean, onDelta: (Float, Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, drag ->
                    change.consume()
                    onDelta(drag.x * TOUCH_GAIN, drag.y * TOUCH_GAIN)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Touchpad", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HostLaserSync(
    enabled: Boolean,
    hostLaser: HostLaserState,
    onToggle: () -> Unit,
    onConfirmOff: () -> Unit,
    onConfirmOn: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            "Google Slides laser sync (L is a toggle)",
            style = MaterialTheme.typography.labelMedium
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onToggle, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Send L") }
            OutlinedButton(
                onClick = onConfirmOff,
                enabled = enabled && hostLaser != HostLaserState.AssumedOff,
                modifier = Modifier.weight(1f)
            ) { Text("Laser is off") }
            OutlinedButton(
                onClick = onConfirmOn,
                enabled = enabled && hostLaser != HostLaserState.AssumedOn,
                modifier = Modifier.weight(1f)
            ) { Text("Laser is on") }
        }
    }
}

private const val TOUCH_GAIN = 1.5f

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
