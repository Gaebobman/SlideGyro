package io.github.gaebobman.slidegyro.presentation.presenter

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import io.github.gaebobman.slidegyro.ui.theme.Clay
import io.github.gaebobman.slidegyro.ui.theme.Olive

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
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setVisible(true)
                Lifecycle.Event.ON_PAUSE -> { viewModel.setVisible(false); viewModel.onHostPause() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) viewModel.setVisible(true)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setVisible(false)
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

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ProfileSegmented(
                selected = state.profile,
                enabled = !laserOn,
                onSelect = viewModel::setProfile
            )

            StatusLine(
                hostName = connection.deviceName,
                connected = connected,
                presentation = state.presentation,
                profile = state.profile,
                hostLaser = state.hostLaser
            )
            noticeText(state.notice)?.let { Callout(it) }
            if (!connected) PairCard()

            Spacer(Modifier.height(4.dp))
            if (connected && settings.volumeKeys && !latchLaser) {
                Text(
                    "Aim the top edge · hold Volume Down for laser · Volume Up for next",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LaserButton(
                enabled = connected,
                active = laserOn,
                latch = latchLaser,
                onDown = { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.laserDown() },
                onUp = { haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.laserUp() },
                onCancel = { viewModel.laserCancel() }
            )
            Spacer(Modifier.height(4.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SlideButton("Previous", Icons.AutoMirrored.Outlined.ArrowBack, connected, Modifier.weight(1f)) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.previous()
                }
                SlideButton("Next", Icons.AutoMirrored.Outlined.ArrowForward, connected, Modifier.weight(1f)) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.next()
                }
            }

            if (mouseMode || latchLaser) {
                Touchpad(enabled = connected, onDelta = viewModel::onTouchDelta)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ToolButton("Mouse", Icons.Outlined.Mouse, connected && !laserOn, mouseMode, Modifier.weight(1f)) {
                    viewModel.setMouseMode(!mouseMode)
                }
                ToolButton("Click", Icons.Outlined.TouchApp, connected, false, Modifier.weight(1f)) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.leftClick()
                }
                ToolButton("Blank", Icons.Outlined.DarkMode, connected, false, Modifier.weight(1f)) {
                    haptic(HapticFeedbackConstants.VIRTUAL_KEY); viewModel.blackScreen()
                }
                ToolButton("Calibrate", Icons.Outlined.CenterFocusStrong, motionAvailable && !laserOn && !mouseMode, false, Modifier.weight(1f)) {
                    viewModel.calibrate()
                }
                ToolButton("Tune", Icons.Outlined.Tune, true, false, Modifier.weight(1f)) { showSettings = true }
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

            TextButton(onClick = { confirmExit = true }, enabled = connected && !laserOn) {
                Icon(Icons.Outlined.Close, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("End slideshow")
            }
            Spacer(Modifier.height(8.dp))
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("End the slideshow?") },
            text = { Text("Sends Esc to the presentation on the host.") },
            confirmButton = {
                TextButton(onClick = { confirmExit = false; viewModel.exitPresentation() }) { Text("End slideshow") }
            },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Cancel") } }
        )
    }

    when (val c = calibration) {
        CalibrationUi.Idle -> Unit
        CalibrationUi.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Calibrating") },
            text = { Text("Keep the phone still on a table for a second.") },
            confirmButton = {}
        )
        is CalibrationUi.Done -> AlertDialog(
            onDismissRequest = viewModel::dismissCalibration,
            title = { Text(if (c.result.ok) "Calibrated" else "Calibration failed") },
            text = { Text(calibrationText(c.result)) },
            confirmButton = { TextButton(onClick = viewModel::dismissCalibration) { Text("Done") } }
        )
    }

    if (showSettings) {
        PresenterSettingsSheet(
            settings = settings,
            viewModel = viewModel,
            diagnostics = "Mode ${state.presentation.name} · Sensor ${state.motionSourceKind.name}",
            onDismiss = { showSettings = false }
        )
    }
}

private val PresentationProfile.title: String
    get() = when (this) {
        PresentationProfile.POWERPOINT_WINDOWS, PresentationProfile.POWERPOINT_MACOS -> "PowerPoint"
        PresentationProfile.GOOGLE_SLIDES -> "Slides"
    }

private val PresentationProfile.caption: String
    get() = when (this) {
        PresentationProfile.POWERPOINT_WINDOWS -> "Windows"
        PresentationProfile.POWERPOINT_MACOS -> "macOS"
        PresentationProfile.GOOGLE_SLIDES -> "Google"
    }

@Composable
private fun ProfileSegmented(selected: PresentationProfile, enabled: Boolean, onSelect: (PresentationProfile) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        PresentationProfile.entries.forEach { p ->
            val isSel = p == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSel) cs.surface else Color.Transparent)
                    .then(if (isSel) Modifier.border(1.dp, cs.outline, RoundedCornerShape(12.dp)) else Modifier)
                    .pointerInput(enabled, p) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown()
                            if (waitForUpOrCancellation() != null) onSelect(p)
                        }
                    }
                    .semantics { contentDescription = p.label }
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    p.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSel) cs.onSurface else cs.onSurfaceVariant
                )
                Text(p.caption, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusLine(
    hostName: String?,
    connected: Boolean,
    presentation: PresentationState,
    profile: PresentationProfile,
    hostLaser: HostLaserState
) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (connected) Olive else cs.outline)
        )
        Text(
            if (connected) (hostName ?: "Host") else "No host",
            style = MaterialTheme.typography.titleSmall,
            color = cs.onBackground,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        val right = when {
            !connected -> "Not connected"
            presentation.isLaser -> "Laser on"
            presentation == PresentationState.MouseTracking -> "Pointer"
            profile.laserStyle == LaserCommandStyle.TOGGLE -> when (hostLaser) {
                HostLaserState.Unknown -> "Laser state unknown"
                HostLaserState.AssumedOff -> "Ready"
                HostLaserState.AssumedOn -> "Laser likely on"
            }
            else -> "Ready"
        }
        Text(right, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun Callout(text: String) {
    val cs = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = cs.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cs.primaryContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
}

private fun noticeText(n: SessionNotice): String? = when (n) {
    SessionNotice.None, SessionNotice.NotConnected -> null
    SessionNotice.LaserStateUnknown ->
        "Slides laser state is unknown, so L won't be sent automatically. Check the screen, then tell SlideGyro below."
    SessionNotice.KeySendFailed -> "A key didn't go through. The host may be out of sync; nothing was retried."
    SessionNotice.MotionUnavailable -> "No motion sensor. Use the touchpad to move the pointer."
}

private fun calibrationText(r: io.github.gaebobman.slidegyro.domain.motion.CalibrationResult): String = when (r.status) {
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.OK ->
        "Sensor bias removed from ${r.samples} samples. The pointer should hold still."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.MOVED -> "The phone moved. Rest it on a table and try again."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.TOO_FEW_SAMPLES -> "Too few sensor samples (${r.samples})."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.MOTION_UNAVAILABLE -> "This phone has no motion sensor."
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.BUSY,
    io.github.gaebobman.slidegyro.domain.motion.CalibrationResult.Status.NOT_SUPPORTED_WHILE_TRACKING -> "Stop the laser or pointer first."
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
    val cs = MaterialTheme.colorScheme
    val currentActive by rememberUpdatedState(active)
    val halo by animateFloatAsState(if (active) 1f else 0f, tween(180), label = "halo")
    val ring = if (enabled) Clay else cs.outline
    Box(
        modifier = Modifier
            .size(232.dp)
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
        // Outer halo, grows while the laser is on
        Box(
            Modifier
                .size(232.dp)
                .clip(CircleShape)
                .background(Clay.copy(alpha = 0.10f * halo))
        )
        // Hairline ring
        Box(
            Modifier
                .size(200.dp)
                .clip(CircleShape)
                .border(1.dp, ring.copy(alpha = if (enabled) 0.45f else 0.6f), CircleShape)
        )
        // Face
        Box(
            Modifier
                .size(176.dp)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> cs.surfaceVariant
                        active -> Clay
                        else -> cs.surface
                    }
                )
                .border(1.dp, if (active) Clay else cs.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White else ring)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Laser",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (active) Color.White else cs.onSurface
                )
                Text(
                    when {
                        !enabled -> "Connect a host first"
                        latch -> if (active) "Tap to stop" else "Tap to start"
                        else -> if (active) "Release to stop" else "Press and hold"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = if (active) Color.White.copy(alpha = 0.85f) else cs.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SlideButton(label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val content = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.35f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surface)
            .border(1.dp, cs.outline, RoundedCornerShape(20.dp))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    if (waitForUpOrCancellation() != null) onClick()
                }
            }
            .semantics { contentDescription = label }
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
private fun ToolButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val tint = when {
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.4f)
        selected -> Color.White
        else -> cs.onSurface
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Clay else Color.Transparent)
            .pointerInput(enabled, onClick) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    if (waitForUpOrCancellation() != null) onClick()
                }
            }
            .semantics { contentDescription = label }
            .padding(vertical = 10.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun Touchpad(enabled: Boolean, onDelta: (Float, Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(cs.surface)
            .border(1.dp, cs.outline, RoundedCornerShape(20.dp))
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, drag ->
                    change.consume()
                    onDelta(drag.x * TOUCH_GAIN, drag.y * TOUCH_GAIN)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text("Drag to move the pointer", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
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
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, cs.outline, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Slides laser", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        Text(
            "L toggles the laser and its state can't be read back. If the phone and the screen disagree, say which is true.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onConfirmOff, enabled = enabled && hostLaser != HostLaserState.AssumedOff, modifier = Modifier.weight(1f)) {
                Text("It's off", maxLines = 1)
            }
            OutlinedButton(onClick = onConfirmOn, enabled = enabled && hostLaser != HostLaserState.AssumedOn, modifier = Modifier.weight(1f)) {
                Text("It's on", maxLines = 1)
            }
            TextButton(onClick = onToggle, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Send L", maxLines = 1) }
        }
    }
}

/**
 * Pairing has to happen while SlideGyro is open: the HID SDP record only exists while the
 * app is registered (hardware test 2026-11-30: pairing from system settings after leaving
 * the app made Windows bond the phone as a plain phone, and HID connect then timed out).
 */
@Composable
private fun PairCard() {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, cs.outline, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Connect a computer", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        Text(
            "1. Tap Make visible and allow it.\n" +
                "2. On the computer: Bluetooth settings → Add device → choose this phone.\n" +
                "3. Keep SlideGyro open until it shows Connected.\n" +
                "Already paired as a normal phone? Remove it on the computer first.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant
        )
        FilledTonalButton(
            onClick = {
                val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                runCatching { context.startActivity(intent) }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Make visible for 5 minutes") }
    }
}

private const val TOUCH_GAIN = 1.5f

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
