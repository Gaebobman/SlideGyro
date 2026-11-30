package io.github.gaebobman.slidegyro.domain.session

import io.github.gaebobman.slidegyro.domain.model.HidUsage
import io.github.gaebobman.slidegyro.domain.model.KeyChord
import io.github.gaebobman.slidegyro.domain.model.LaserCommandStyle
import io.github.gaebobman.slidegyro.domain.model.PresentationCommand
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile
import io.github.gaebobman.slidegyro.domain.model.ShortcutMapper
import io.github.gaebobman.slidegyro.domain.motion.BiasEstimator
import io.github.gaebobman.slidegyro.domain.motion.CalibrationResult
import io.github.gaebobman.slidegyro.domain.motion.DeltaAccumulator
import io.github.gaebobman.slidegyro.domain.motion.MotionProcessor
import io.github.gaebobman.slidegyro.domain.motion.MotionSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PresentationState {
    Idle, MouseTracking, LaserActivating, LaserTracking, LaserDeactivating, Error;

    val isTracking: Boolean get() = this == MouseTracking || this == LaserTracking
    val isLaser: Boolean get() = this == LaserActivating || this == LaserTracking || this == LaserDeactivating
}

/** What the phone believes about the host's laser. Never a confirmed fact (HID is one-way). */
enum class HostLaserState { Unknown, AssumedOff, AssumedOn }

enum class SessionNotice { None, NotConnected, LaserStateUnknown, KeySendFailed, MotionUnavailable }

data class SessionState(
    val profile: PresentationProfile,
    val connected: Boolean = false,
    val presentation: PresentationState = PresentationState.Idle,
    val hostLaser: HostLaserState = HostLaserState.AssumedOff,
    val notice: SessionNotice = SessionNotice.None,
    val motionSourceKind: MotionSourceKind = MotionSourceKind.NONE
)

/**
 * Single owner of presenter state (docs/architecture.md, "Session controller").
 *
 * All user/system events go through one FIFO channel consumed by one coroutine, so
 * keyboard commands are strictly ordered (e.g. laser ON is fully sent before tracking
 * starts; tracking is stopped and pending motion dropped before laser OFF is sent).
 * The only paths that bypass the queue are the "halt now" paths (disconnect, pause),
 * which stop the sensor and drop motion immediately and then enqueue the cleanup.
 */
class PresentationSessionController(
    private val scope: CoroutineScope,
    private val output: PresenterOutput,
    private val motionSource: MotionSource,
    initialProfile: PresentationProfile = PresentationProfile.DEFAULT,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val navDebounceMs: Long = DEFAULT_NAV_DEBOUNCE_MS
) {
    private sealed interface Event {
        data object LaserDown : Event
        data class LaserUp(val cancelled: Boolean) : Event
        data class Command(val command: PresentationCommand) : Event
        data class MouseMode(val enabled: Boolean) : Event
        data object LeftClick : Event
        data class Profile(val profile: PresentationProfile) : Event
        data class Connection(val connected: Boolean) : Event
        data object HostPause : Event
        data object ManualLaserToggle : Event
        data class ConfirmHostLaser(val state: HostLaserState) : Event
        data class Calibrate(val durationMs: Long, val result: CompletableDeferred<CalibrationResult>) : Event
    }

    private val _state = MutableStateFlow(
        SessionState(profile = initialProfile, motionSourceKind = motionSource.kind)
    )
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val events = Channel<Event>(Channel.UNLIMITED)
    private val processor = MotionProcessor()
    private val accumulator = DeltaAccumulator()

    @Volatile private var linkUp = false
    @Volatile private var acceptMotion = false
    @Volatile private var reportPeriodMs = 1000L / DEFAULT_REPORT_RATE_HZ
    private var everConnected = false
    private var tickerJob: Job? = null
    private val lastNavAt = HashMap<PresentationCommand, Long>()

    private val trackingSink = object : AngularDeltaSink {
        private val px = FloatArray(2)
        override fun onAngularDelta(yawRad: Double, pitchRad: Double, dtSec: Double) {
            if (!acceptMotion) return
            processor.process(yawRad, pitchRad, dtSec, px)
            accumulator.add(px[0], px[1])
        }
    }

    init {
        scope.launch {
            for (e in events) handle(e)
        }
    }

    // ── Public API (non-blocking; safe from the UI thread) ─────────────────────

    fun laserDown() { events.trySend(Event.LaserDown) }
    fun laserUp() { events.trySend(Event.LaserUp(cancelled = false)) }
    fun laserCancel() { events.trySend(Event.LaserUp(cancelled = true)) }
    fun send(command: PresentationCommand) { events.trySend(Event.Command(command)) }
    fun setMouseMode(enabled: Boolean) { events.trySend(Event.MouseMode(enabled)) }
    fun leftClick() { events.trySend(Event.LeftClick) }
    fun setProfile(profile: PresentationProfile) { events.trySend(Event.Profile(profile)) }
    fun toggleHostLaserManually() { events.trySend(Event.ManualLaserToggle) }
    fun confirmHostLaser(state: HostLaserState) { events.trySend(Event.ConfirmHostLaser(state)) }

    fun onConnectionChanged(connected: Boolean) {
        if (!connected) {
            linkUp = false
            haltMotionNow()
        }
        events.trySend(Event.Connection(connected))
    }

    /** Activity pause / screen lock / app backgrounded. */
    fun onHostPause() {
        haltMotionNow()
        events.trySend(Event.HostPause)
    }

    fun updateMotionSettings(settings: MotionSettings) { processor.settings = settings }

    fun setReportRateHz(hz: Int) {
        reportPeriodMs = (1000L / hz.coerceIn(MIN_REPORT_RATE_HZ, MAX_REPORT_RATE_HZ)).coerceAtLeast(1L)
    }

    /** Touchpad input in pixels. Ignored while the laser is switching state. */
    fun onTouchDelta(dx: Float, dy: Float) {
        if (!linkUp) return
        val p = _state.value.presentation
        if (p == PresentationState.LaserActivating || p == PresentationState.LaserDeactivating) return
        accumulator.add(dx, dy)
    }

    suspend fun calibrate(durationMs: Long = 1000L): CalibrationResult {
        val d = CompletableDeferred<CalibrationResult>()
        if (events.trySend(Event.Calibrate(durationMs, d)).isFailure) {
            return CalibrationResult(CalibrationResult.Status.BUSY)
        }
        return d.await()
    }

    // ── Event handling (single consumer) ───────────────────────────────────────

    private suspend fun handle(e: Event) {
        when (e) {
            Event.LaserDown -> onLaserDown()
            is Event.LaserUp -> onLaserUp()
            is Event.Command -> onCommand(e.command)
            is Event.MouseMode -> onMouseMode(e.enabled)
            Event.LeftClick -> if (canSend()) {
                if (!output.tapMouseButton(MOUSE_LEFT)) notice(SessionNotice.KeySendFailed)
            }
            is Event.Profile -> onProfile(e.profile)
            is Event.Connection -> onConnection(e.connected)
            Event.HostPause -> onHostPauseEvent()
            Event.ManualLaserToggle -> onManualToggle()
            is Event.ConfirmHostLaser -> {
                val p = _state.value.presentation
                if (p == PresentationState.Idle || p == PresentationState.Error) {
                    _state.update { it.copy(hostLaser = e.state, notice = SessionNotice.None) }
                }
            }
            is Event.Calibrate -> e.result.complete(runCalibration(e.durationMs))
        }
    }

    private fun canSend(): Boolean {
        val ok = linkUp && _state.value.connected && output.isReady
        if (!ok) notice(SessionNotice.NotConnected)
        return ok
    }

    private suspend fun onLaserDown() {
        val s = _state.value
        if (s.presentation != PresentationState.Idle &&
            s.presentation != PresentationState.MouseTracking &&
            s.presentation != PresentationState.Error
        ) return // duplicate down / still switching
        if (!canSend()) return
        if (s.presentation == PresentationState.MouseTracking) stopTracking()

        _state.update { it.copy(presentation = PresentationState.LaserActivating, notice = SessionNotice.None) }

        var hostLaser = s.hostLaser
        var notice = SessionNotice.None
        when (s.profile.laserStyle) {
            LaserCommandStyle.EXPLICIT -> {
                if (!output.tapChord(ShortcutMapper.chordFor(s.profile, PresentationCommand.LASER_ACTIVATE))) {
                    return failSend()
                }
                hostLaser = HostLaserState.AssumedOn
            }
            LaserCommandStyle.TOGGLE -> when (s.hostLaser) {
                HostLaserState.AssumedOff -> {
                    if (!output.tapChord(ShortcutMapper.chordFor(s.profile, PresentationCommand.LASER_ACTIVATE))) {
                        return failSend()
                    }
                    hostLaser = HostLaserState.AssumedOn
                }
                // Already on (e.g. manual toggle): sending L would turn it off.
                HostLaserState.AssumedOn -> Unit
                // Can't know which way L would flip it; track the pointer but don't toggle.
                HostLaserState.Unknown -> notice = SessionNotice.LaserStateUnknown
            }
        }

        if (!linkUp) {
            // Link dropped while the key was in flight; the Connection event will finish cleanup.
            _state.update { it.copy(presentation = PresentationState.Idle, hostLaser = HostLaserState.Unknown) }
            return
        }
        val motionOk = startTracking()
        _state.update {
            it.copy(
                presentation = PresentationState.LaserTracking,
                hostLaser = hostLaser,
                notice = if (!motionOk && notice == SessionNotice.None) SessionNotice.MotionUnavailable else notice
            )
        }
    }

    private suspend fun onLaserUp() {
        val s = _state.value
        if (s.presentation != PresentationState.LaserTracking &&
            s.presentation != PresentationState.LaserActivating
        ) return
        _state.update { it.copy(presentation = PresentationState.LaserDeactivating) }
        // 1) stop motion first, 2) drop anything queued, 3) only then switch the laser off.
        stopTracking()

        var hostLaser = s.hostLaser
        var failed = false
        if (linkUp && output.isReady) {
            when (s.profile.laserStyle) {
                LaserCommandStyle.EXPLICIT -> {
                    val ok = output.tapChord(ShortcutMapper.chordFor(s.profile, PresentationCommand.LASER_DEACTIVATE))
                    hostLaser = if (ok) HostLaserState.AssumedOff else HostLaserState.Unknown
                    failed = !ok
                }
                LaserCommandStyle.TOGGLE -> if (s.hostLaser == HostLaserState.AssumedOn) {
                    val ok = output.tapChord(ShortcutMapper.chordFor(s.profile, PresentationCommand.LASER_DEACTIVATE))
                    hostLaser = if (ok) HostLaserState.AssumedOff else HostLaserState.Unknown
                    failed = !ok
                }
            }
            output.releaseAll()
        } else {
            hostLaser = HostLaserState.Unknown
        }
        _state.update {
            it.copy(
                presentation = if (failed) PresentationState.Error else PresentationState.Idle,
                hostLaser = hostLaser,
                notice = when {
                    failed -> SessionNotice.KeySendFailed
                    it.notice == SessionNotice.LaserStateUnknown -> SessionNotice.LaserStateUnknown
                    else -> SessionNotice.None
                }
            )
        }
    }

    /** Key send failed: never retry a toggle, mark host state unknown, release everything. */
    private suspend fun failSend() {
        stopTracking()
        output.releaseAll()
        _state.update {
            it.copy(
                presentation = PresentationState.Error,
                hostLaser = HostLaserState.Unknown,
                notice = SessionNotice.KeySendFailed
            )
        }
    }

    private suspend fun onCommand(command: PresentationCommand) {
        if (command == PresentationCommand.LASER_ACTIVATE || command == PresentationCommand.LASER_DEACTIVATE) return
        if (!canSend()) return
        val now = nowMs()
        val last = lastNavAt[command]
        if (last != null && now - last < navDebounceMs) return // touch bounce
        lastNavAt[command] = now
        val ok = output.tapChord(ShortcutMapper.chordFor(_state.value.profile, command))
        if (!ok) notice(SessionNotice.KeySendFailed)
    }

    private suspend fun onMouseMode(enabled: Boolean) {
        val s = _state.value
        if (enabled) {
            if (s.presentation != PresentationState.Idle && s.presentation != PresentationState.Error) return
            if (!canSend()) return
            val motionOk = startTracking()
            _state.update {
                it.copy(
                    presentation = PresentationState.MouseTracking,
                    notice = if (motionOk) SessionNotice.None else SessionNotice.MotionUnavailable
                )
            }
        } else if (s.presentation == PresentationState.MouseTracking) {
            stopTracking()
            if (linkUp && output.isReady) output.releaseAll()
            _state.update { it.copy(presentation = PresentationState.Idle, notice = SessionNotice.None) }
        }
    }

    private suspend fun onProfile(profile: PresentationProfile) {
        val s = _state.value
        if (s.profile == profile) return
        if (s.presentation.isLaser) onLaserUp()
        if (_state.value.presentation == PresentationState.MouseTracking) onMouseMode(false)
        // Profile change re-initialises the session; the user starts with the host laser off.
        _state.update {
            it.copy(
                profile = profile,
                presentation = PresentationState.Idle,
                hostLaser = HostLaserState.AssumedOff,
                notice = SessionNotice.None
            )
        }
    }

    private fun onConnection(connected: Boolean) {
        val s = _state.value
        if (connected) {
            if (s.connected) return
            linkUp = true
            // First connection in this app run: assume the host laser starts off.
            // After any disconnect the host may have changed: Unknown.
            val hostLaser = if (everConnected) HostLaserState.Unknown else HostLaserState.AssumedOff
            everConnected = true
            accumulator.clear()
            startTicker()
            _state.update {
                it.copy(
                    connected = true,
                    presentation = PresentationState.Idle,
                    hostLaser = hostLaser,
                    notice = if (hostLaser == HostLaserState.Unknown && it.profile.laserStyle == LaserCommandStyle.TOGGLE)
                        SessionNotice.LaserStateUnknown else SessionNotice.None
                )
            }
        } else {
            linkUp = false
            stopTracking()
            stopTicker()
            _state.update {
                it.copy(
                    connected = false,
                    presentation = PresentationState.Idle,
                    hostLaser = if (everConnected) HostLaserState.Unknown else it.hostLaser,
                    notice = SessionNotice.None
                )
            }
        }
    }

    private suspend fun onHostPauseEvent() {
        val p = _state.value.presentation
        when {
            p.isLaser -> onLaserUp()
            p == PresentationState.MouseTracking -> onMouseMode(false)
        }
    }

    private suspend fun onManualToggle() {
        val s = _state.value
        if (s.profile.laserStyle != LaserCommandStyle.TOGGLE) return
        if (s.presentation != PresentationState.Idle && s.presentation != PresentationState.Error) return
        if (!canSend()) return
        val ok = output.tapChord(KeyChord(HidUsage.L))
        val next = if (!ok) HostLaserState.Unknown else when (s.hostLaser) {
            HostLaserState.AssumedOff -> HostLaserState.AssumedOn
            HostLaserState.AssumedOn -> HostLaserState.AssumedOff
            HostLaserState.Unknown -> HostLaserState.Unknown
        }
        _state.update {
            it.copy(
                hostLaser = next,
                notice = when {
                    !ok -> SessionNotice.KeySendFailed
                    next == HostLaserState.Unknown -> SessionNotice.LaserStateUnknown
                    else -> SessionNotice.None
                }
            )
        }
    }

    private suspend fun runCalibration(durationMs: Long): CalibrationResult {
        val p = _state.value.presentation
        if (p != PresentationState.Idle && p != PresentationState.Error) {
            return CalibrationResult(CalibrationResult.Status.NOT_SUPPORTED_WHILE_TRACKING)
        }
        if (motionSource.kind == MotionSourceKind.NONE) {
            return CalibrationResult(CalibrationResult.Status.MOTION_UNAVAILABLE)
        }
        val estimator = BiasEstimator()
        val started = motionSource.start { yaw, pitch, dt ->
            if (dt > 0 && dt <= MotionProcessor.MAX_DT_SEC) estimator.add(yaw / dt, pitch / dt)
        }
        if (!started) return CalibrationResult(CalibrationResult.Status.MOTION_UNAVAILABLE)
        try {
            delay(durationMs)
        } finally {
            motionSource.stop()
        }
        val result = estimator.result()
        // Samples above come straight from the source, so this is the raw bias.
        if (result.ok) {
            processor.biasYaw = result.biasYaw
            processor.biasPitch = result.biasPitch
        }
        return result
    }

    // ── Tracking & report scheduling ───────────────────────────────────────────

    /** Fresh reference orientation every time: nothing from the previous session is reused. */
    private fun startTracking(): Boolean {
        motionSource.stop()
        processor.reset()
        accumulator.clear()
        output.discardMotion()
        acceptMotion = true
        return motionSource.start(trackingSink)
    }

    private fun stopTracking() {
        acceptMotion = false
        motionSource.stop()
        accumulator.clear()
        output.discardMotion()
    }

    private fun haltMotionNow() {
        acceptMotion = false
        motionSource.stop()
        accumulator.clear()
        output.discardMotion()
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            val step = IntArray(2)
            while (isActive) {
                delay(reportPeriodMs)
                if (!linkUp) continue
                accumulator.drain(step)
                if (step[0] != 0 || step[1] != 0) output.queueMotion(step[0], step[1])
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun notice(n: SessionNotice) {
        _state.update { it.copy(notice = n) }
    }

    companion object {
        const val DEFAULT_REPORT_RATE_HZ = 60
        const val MIN_REPORT_RATE_HZ = 30
        const val MAX_REPORT_RATE_HZ = 125
        const val DEFAULT_NAV_DEBOUNCE_MS = 150L
        const val MOUSE_LEFT = 0x01
    }
}
