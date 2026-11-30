package io.github.gaebobman.slidegyro.domain.session

import io.github.gaebobman.slidegyro.domain.model.HidModifier
import io.github.gaebobman.slidegyro.domain.model.HidUsage
import io.github.gaebobman.slidegyro.domain.model.KeyChord
import io.github.gaebobman.slidegyro.domain.model.PresentationCommand
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile
import io.github.gaebobman.slidegyro.domain.motion.CalibrationResult
import io.github.gaebobman.slidegyro.domain.motion.MotionSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records everything the controller sends to the "host". */
class FakeOutput : PresenterOutput {
    val log = mutableListOf<String>()
    var ready = true
    var failKeys = false
    /** If set, the next tapChord suspends until completed (simulates an in-flight report). */
    var gate: CompletableDeferred<Unit>? = null
    override val isReady get() = ready

    override suspend fun tapChord(chord: KeyChord): Boolean {
        gate?.let { gate = null; it.await() }
        log += "key:%02X/%02X".format(chord.usage, chord.modifiers)
        return !failKeys
    }
    override fun queueMotion(dx: Int, dy: Int) { log += "move:$dx,$dy" }
    override fun discardMotion() { log += "discard" }
    override suspend fun tapMouseButton(buttonMask: Int): Boolean { log += "click:$buttonMask"; return true }
    override suspend fun releaseAll(): Boolean { log += "releaseAll"; return true }

    fun keys() = log.filter { it.startsWith("key:") }
    fun clear() = log.clear()
}

class FakeMotion(override val kind: MotionSourceKind = MotionSourceKind.GAME_ROTATION_VECTOR) : MotionSource {
    override var beamAxis = io.github.gaebobman.slidegyro.domain.motion.BeamAxis.TOP_EDGE
    var sink: AngularDeltaSink? = null
    var starts = 0
    override fun start(sink: AngularDeltaSink): Boolean {
        if (kind == MotionSourceKind.NONE) return false
        starts++; this.sink = sink; return true
    }
    override fun stop() { sink = null }
    val running get() = sink != null
    /** Emit a yaw turn producing ~[px] pixels to the right with linear settings. */
    fun emitRight(deg: Double) = sink?.onAngularDelta(-deg * Math.PI / 180, 0.0, 0.01)
}

@OptIn(ExperimentalCoroutinesApi::class)
class PresentationSessionControllerTest {

    private val L_CTRL = "key:%02X/%02X".format(HidUsage.L, HidModifier.LEFT_CTRL)
    private val A_CTRL = "key:%02X/%02X".format(HidUsage.A, HidModifier.LEFT_CTRL)
    private val L_CMD = "key:%02X/%02X".format(HidUsage.L, HidModifier.LEFT_GUI)
    private val A_CMD = "key:%02X/%02X".format(HidUsage.A, HidModifier.LEFT_GUI)
    private val L_PLAIN = "key:%02X/00".format(HidUsage.L)
    private val RIGHT = "key:%02X/00".format(HidUsage.RIGHT_ARROW)

    private class Rig(val scope: TestScope, profile: PresentationProfile, motionKind: MotionSourceKind) {
        val out = FakeOutput()
        val motion = FakeMotion(motionKind)
        var now = 0L
        val c = PresentationSessionController(
            scope.backgroundScope, out, motion, profile, nowMs = { now }
        ).also {
            it.updateMotionSettings(MotionSettings(holdBandDeg = 0f, pixelsPerDegree = 10f, smoothing = 0f, deadZoneDegPerSec = 0f, acceleration = 0f))
        }
        val state get() = c.state.value
        fun connect() { c.onConnectionChanged(true); scope.runCurrent() }
    }

    private fun TestScope.rig(
        profile: PresentationProfile = PresentationProfile.POWERPOINT_WINDOWS,
        motionKind: MotionSourceKind = MotionSourceKind.GAME_ROTATION_VECTOR,
        connect: Boolean = true
    ) = Rig(this, profile, motionKind).also { if (connect) it.connect() }

    @Test
    fun laserActivateMotionDeactivateOrdering() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        assertEquals(PresentationState.LaserTracking, r.state.presentation)
        assertEquals(HostLaserState.AssumedOn, r.state.hostLaser)
        assertTrue(r.motion.running)

        r.motion.emitRight(2.0)          // 20 px
        advanceTimeBy(20); runCurrent()  // at least one 60 Hz tick
        r.c.laserUp(); runCurrent()

        val log = r.out.log
        val on = log.indexOf(L_CTRL)
        val firstMove = log.indexOfFirst { it.startsWith("move:") }
        val off = log.indexOf(A_CTRL)
        assertTrue("laser on before motion: $log", on in 0 until firstMove)
        assertTrue("motion before laser off: $log", firstMove < off)
        assertEquals("move:20,0", log[firstMove])
        // tracking stopped and queue dropped before the OFF command, then release reports
        val discardBeforeOff = log.subList(firstMove, off).contains("discard")
        assertTrue("discard before off: $log", discardBeforeOff)
        assertEquals("releaseAll", log.last())
        assertFalse(r.motion.running)
        assertEquals(PresentationState.Idle, r.state.presentation)
        assertEquals(HostLaserState.AssumedOff, r.state.hostLaser)
    }

    @Test
    fun noMotionAfterRelease() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        val sink = r.motion.sink!!
        r.c.laserUp(); runCurrent()
        r.out.clear()
        sink.onAngularDelta(-1.0, 0.0, 0.01) // late sample from the sensor thread
        advanceTimeBy(100); runCurrent()
        assertTrue(r.out.log.none { it.startsWith("move:") })
    }

    @Test
    fun macProfileUsesCommand() = runTest {
        val r = rig(PresentationProfile.POWERPOINT_MACOS)
        r.c.laserDown(); runCurrent(); r.c.laserUp(); runCurrent()
        assertEquals(listOf(L_CMD, A_CMD), r.out.keys())
    }

    @Test
    fun duplicateLaserDownIsIgnored() = runTest {
        val r = rig()
        r.c.laserDown(); r.c.laserDown(); r.c.laserDown(); runCurrent()
        r.c.laserUp(); r.c.laserUp(); runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
        assertEquals(1, r.motion.starts)
    }

    @Test
    fun quickTapStillPairsOnAndOff() = runTest {
        val r = rig()
        r.c.laserDown(); r.c.laserUp() // both queued before the loop runs
        runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
        assertEquals(PresentationState.Idle, r.state.presentation)
    }

    @Test
    fun touchCancelDeactivates() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        r.c.laserCancel(); runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
        assertFalse(r.motion.running)
        assertEquals(PresentationState.Idle, r.state.presentation)
    }

    @Test
    fun activityPauseStopsSensorImmediatelyThenDeactivates() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        r.c.onHostPause()
        assertFalse("sensor stopped synchronously", r.motion.running)
        runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
        assertEquals("releaseAll", r.out.log.last())
        assertEquals(PresentationState.Idle, r.state.presentation)
    }

    @Test
    fun disconnectDuringTrackingStopsAndClears() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        r.motion.emitRight(5.0)
        r.out.ready = false
        r.c.onConnectionChanged(false)
        assertFalse(r.motion.running)
        runCurrent(); advanceTimeBy(100); runCurrent()
        assertTrue(r.out.log.none { it.startsWith("move:") })
        assertEquals(listOf(L_CTRL), r.out.keys()) // nothing sent over a dead link
        assertEquals(PresentationState.Idle, r.state.presentation)
        assertEquals(HostLaserState.Unknown, r.state.hostLaser)
        assertFalse(r.state.connected)
    }

    @Test
    fun disconnectWhileActivatingDoesNotStartTracking() = runTest {
        val r = rig()
        val gate = CompletableDeferred<Unit>()
        r.out.gate = gate
        r.c.laserDown(); runCurrent()
        assertEquals(PresentationState.LaserActivating, r.state.presentation)
        r.c.onConnectionChanged(false)
        gate.complete(Unit); runCurrent()
        assertFalse(r.motion.running)
        assertEquals(PresentationState.Idle, r.state.presentation)
        assertFalse(r.state.connected)
    }

    @Test
    fun keyboardFailureMarksUnknownAndNeverRetries() = runTest {
        val r = rig(PresentationProfile.GOOGLE_SLIDES)
        r.out.failKeys = true
        r.c.laserDown(); runCurrent()
        assertEquals(listOf(L_PLAIN), r.out.keys()) // exactly one attempt
        assertEquals(PresentationState.Error, r.state.presentation)
        assertEquals(HostLaserState.Unknown, r.state.hostLaser)
        assertEquals(SessionNotice.KeySendFailed, r.state.notice)
        assertFalse(r.motion.running)
        assertTrue(r.out.log.contains("releaseAll"))
        r.c.laserUp(); runCurrent()
        assertEquals(1, r.out.keys().size)
    }

    @Test
    fun googleSlidesToggleTracksAssumedState() = runTest {
        val r = rig(PresentationProfile.GOOGLE_SLIDES)
        assertEquals(HostLaserState.AssumedOff, r.state.hostLaser) // first use premise
        r.c.laserDown(); runCurrent()
        assertEquals(HostLaserState.AssumedOn, r.state.hostLaser)
        r.c.laserUp(); runCurrent()
        assertEquals(HostLaserState.AssumedOff, r.state.hostLaser)
        assertEquals(listOf(L_PLAIN, L_PLAIN), r.out.keys())
    }

    @Test
    fun googleSlidesUnknownAfterReconnectDoesNotToggle() = runTest {
        val r = rig(PresentationProfile.GOOGLE_SLIDES)
        r.c.onConnectionChanged(false); runCurrent()
        r.connect()
        assertEquals(HostLaserState.Unknown, r.state.hostLaser)
        assertEquals(SessionNotice.LaserStateUnknown, r.state.notice)
        r.c.laserDown(); runCurrent()
        assertEquals(PresentationState.LaserTracking, r.state.presentation) // pointer still tracks
        r.c.laserUp(); runCurrent()
        assertTrue("no L sent while state unknown", r.out.keys().isEmpty())
        // user resyncs
        r.c.confirmHostLaser(HostLaserState.AssumedOff); runCurrent()
        r.c.laserDown(); runCurrent(); r.c.laserUp(); runCurrent()
        assertEquals(listOf(L_PLAIN, L_PLAIN), r.out.keys())
    }

    @Test
    fun googleSlidesManualToggle() = runTest {
        val r = rig(PresentationProfile.GOOGLE_SLIDES)
        r.c.toggleHostLaserManually(); runCurrent()
        assertEquals(HostLaserState.AssumedOn, r.state.hostLaser)
        // press-and-hold while already on: no toggle on press, toggle off on release
        r.c.laserDown(); runCurrent()
        r.c.laserUp(); runCurrent()
        assertEquals(listOf(L_PLAIN, L_PLAIN), r.out.keys())
        assertEquals(HostLaserState.AssumedOff, r.state.hostLaser)
    }

    @Test
    fun manualToggleIgnoredForPowerPoint() = runTest {
        val r = rig(PresentationProfile.POWERPOINT_WINDOWS)
        r.c.toggleHostLaserManually(); runCurrent()
        assertTrue(r.out.keys().isEmpty())
    }

    @Test
    fun profileChangeDuringLaserDeactivatesWithOldProfile() = runTest {
        val r = rig(PresentationProfile.POWERPOINT_WINDOWS)
        r.c.laserDown(); runCurrent()
        r.c.setProfile(PresentationProfile.GOOGLE_SLIDES); runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
        assertEquals(PresentationProfile.GOOGLE_SLIDES, r.state.profile)
        assertEquals(PresentationState.Idle, r.state.presentation)
        assertEquals(HostLaserState.AssumedOff, r.state.hostLaser)
        assertFalse(r.motion.running)
    }

    @Test
    fun slideNavigationOneReportPairPerTapAndDebounced() = runTest {
        val r = rig()
        r.c.send(PresentationCommand.NEXT_SLIDE); runCurrent()
        r.now = 50; r.c.send(PresentationCommand.NEXT_SLIDE); runCurrent()   // bounce -> dropped
        r.now = 400; r.c.send(PresentationCommand.NEXT_SLIDE); runCurrent()  // deliberate -> sent
        assertEquals(listOf(RIGHT, RIGHT), r.out.keys())
    }

    @Test
    fun commandsRequireConnection() = runTest {
        val r = rig(connect = false)
        r.c.send(PresentationCommand.NEXT_SLIDE); r.c.laserDown(); runCurrent()
        assertTrue(r.out.keys().isEmpty())
        assertEquals(SessionNotice.NotConnected, r.state.notice)
        assertFalse(r.motion.running)
    }

    @Test
    fun laserCommandsCannotBeSentAsPlainCommands() = runTest {
        val r = rig()
        r.c.send(PresentationCommand.LASER_ACTIVATE); runCurrent()
        assertTrue(r.out.keys().isEmpty())
    }

    @Test
    fun mouseModeTracksWithoutLaserKeys() = runTest {
        val r = rig()
        r.c.setMouseMode(true); runCurrent()
        assertEquals(PresentationState.MouseTracking, r.state.presentation)
        r.motion.emitRight(1.0); advanceTimeBy(20); runCurrent()
        r.c.leftClick(); runCurrent()
        r.c.setMouseMode(false); runCurrent()
        assertTrue(r.out.keys().isEmpty())
        assertTrue(r.out.log.contains("move:10,0"))
        assertTrue(r.out.log.contains("click:1"))
        assertEquals("releaseAll", r.out.log.last())
        assertFalse(r.motion.running)
    }

    @Test
    fun laserFromMouseModeRestartsReference() = runTest {
        val r = rig()
        r.c.setMouseMode(true); runCurrent()
        r.c.laserDown(); runCurrent()
        assertEquals(2, r.motion.starts) // fresh baseline for the laser session
        assertEquals(PresentationState.LaserTracking, r.state.presentation)
    }

    @Test
    fun touchpadFallbackWithoutSensor() = runTest {
        val r = rig(motionKind = MotionSourceKind.NONE)
        r.c.laserDown(); runCurrent()
        assertEquals(PresentationState.LaserTracking, r.state.presentation)
        assertEquals(SessionNotice.MotionUnavailable, r.state.notice)
        r.c.onTouchDelta(12.5f, -3f); advanceTimeBy(20); runCurrent()
        assertTrue(r.out.log.contains("move:12,-3"))
        r.c.laserUp(); runCurrent()
        assertEquals(listOf(L_CTRL, A_CTRL), r.out.keys())
    }

    @Test
    fun largeMotionIsSplitAcrossReports() = runTest {
        val r = rig()
        r.c.laserDown(); runCurrent()
        r.motion.emitRight(30.0) // 300 px
        advanceTimeBy(17 * 4); runCurrent()
        val moves = r.out.log.filter { it.startsWith("move:") }
        assertEquals(listOf("move:127,0", "move:127,0", "move:46,0"), moves)
    }

    @Test
    fun reportRateIsIndependentOfSensorRate() = runTest {
        val r = rig()
        r.c.setReportRateHz(60)
        r.c.laserDown(); runCurrent()
        repeat(100) { r.motion.emitRight(0.1) } // 100 sensor samples, 1 px each
        advanceTimeBy(17); runCurrent()
        val moves = r.out.log.filter { it.startsWith("move:") }
        assertEquals(listOf("move:100,0"), moves) // coalesced into one report per tick
    }

    @Test
    fun calibrationStoresBiasAndRejectsWhileTracking() = runTest {
        val r = rig()
        val job = async { r.c.calibrate(500) }
        runCurrent()
        repeat(50) { r.motion.sink?.onAngularDelta(0.0001, 0.0, 0.01) } // 0.01 rad/s bias
        advanceTimeBy(600); runCurrent()
        val res = job.await()
        assertEquals(CalibrationResult.Status.OK, res.status)
        assertEquals(0.01f, res.biasYaw, 1e-5f)
        assertFalse(r.motion.running)

        r.c.laserDown(); runCurrent()
        val busy = async { r.c.calibrate(100) }
        runCurrent()
        assertEquals(CalibrationResult.Status.NOT_SUPPORTED_WHILE_TRACKING, busy.await().status)
    }
}
