package io.github.gaebobman.slidegyro.domain.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class MotionProcessorTest {

    private val deg = PI / 180
    private val out = FloatArray(2)
    private fun proc(s: MotionSettings) = MotionProcessor(s)
    private val linear = MotionSettings(
        mapping = PointerMapping.ACCELERATED,
        pixelsPerDegree = 50f, smoothing = 0f, deadZoneDegPerSec = 0f, acceleration = 0f
    )
    private val direct = MotionSettings(mapping = PointerMapping.DIRECT, holdBandDeg = 0f, pixelsPerDegree = 50f, smoothing = 0f)

    @Test
    fun directIsLinearInAngle() {
        val p = proc(direct)
        var x = 0f
        repeat(10) { p.process(-0.1 * deg, 0.0, 0.01, out); x += out[0] }
        assertEquals(50f, x, 0.01f) // 1 deg right -> 50 px, regardless of speed
    }

    @Test
    fun directKeepsSlowMotionThatVelocityDeadZoneDropped() {
        val p = proc(direct.copy(holdBandDeg = 0.08f))
        var x = 0f
        // 0.5 deg/s for 2 s = 1 deg turned slowly
        repeat(200) { p.process(-0.005 * deg, 0.0, 0.01, out); x += out[0] }
        assertEquals(50f - 0.08f * 50f, x, 0.05f) // only the hold band is "owed", nothing lost
    }

    @Test
    fun directReturnsToStartWhenPhoneReturns() {
        val p = proc(direct.copy(holdBandDeg = 0.08f, smoothing = 0.4f))
        var x = 0f; var y = 0f
        repeat(50) { p.process(-0.3 * deg, 0.2 * deg, 0.01, out); x += out[0]; y += out[1] }   // fast out
        repeat(500) { p.process(0.03 * deg, -0.02 * deg, 0.01, out); x += out[0]; y += out[1] } // slow back
        repeat(50) { p.process(0.0, 0.0, 0.01, out); x += out[0]; y += out[1] }                 // settle
        // within the hold band (0.08 deg = 4 px) of the start
        assertTrue("x=$x", abs(x) <= 4.1f)
        assertTrue("y=$y", abs(y) <= 4.1f)
    }

    @Test
    fun directHoldBandSuppressesJitter() {
        val p = proc(direct.copy(holdBandDeg = 0.08f))
        var total = 0f
        repeat(400) { i ->
            val j = if (i % 2 == 0) 0.04 * deg else -0.04 * deg // +-0.04 deg tremor
            p.process(j, -j, 0.01, out); total += abs(out[0]) + abs(out[1])
        }
        assertEquals(0f, total, 0f)
    }

    @Test
    fun sensitivityIsPixelsPerDegree() {
        val p = proc(linear)
        p.process(yawRad = -1 * deg, pitchRad = 0.0, dtSec = 0.01, out = out) // turn right 1 deg
        assertEquals(50f, out[0], 0.01f)
        assertEquals(0f, out[1], 0.001f)
    }

    @Test
    fun axisDirections() {
        val p = proc(linear)
        p.process(1 * deg, 1 * deg, 0.01, out) // turn left + tilt up
        assertTrue(out[0] < 0) // cursor left
        assertTrue(out[1] < 0) // cursor up
    }

    @Test
    fun inversion() {
        val p = proc(linear.copy(invertX = true, invertY = true))
        p.process(1 * deg, 1 * deg, 0.01, out)
        assertTrue(out[0] > 0 && out[1] > 0)
    }

    @Test
    fun deadZoneSuppressesSlowDrift() {
        val p = proc(linear.copy(deadZoneDegPerSec = 1f))
        // 0.5 deg/s drift for 10 s at 100 Hz -> no movement at all
        var total = 0f
        repeat(1000) { p.process(0.005 * deg, 0.0, 0.01, out); total += abs(out[0]) + abs(out[1]) }
        assertEquals(0f, total, 0f)
    }

    @Test
    fun deadZoneIsScaledNotStepped() {
        val p = proc(linear.copy(deadZoneDegPerSec = 1f))
        p.process(-1.1 * deg * 0.01, 0.0, 0.01, out) // 1.1 deg/s, just above threshold
        // effective 0.1 deg/s * 0.01 s * 50 px/deg = 0.05 px
        assertEquals(0.05f, out[0], 0.002f)
    }

    @Test
    fun lowPassSmoothsStep() {
        val p = proc(linear.copy(smoothing = 0.5f))
        p.process(0.0, 0.0, 0.01, out)              // initialise at rest
        p.process(-10 * deg * 0.01, 0.0, 0.01, out) // step to 10 deg/s
        assertEquals(2.5f, out[0], 0.01f)           // unfiltered would be 5 px; EMA 0.5 gives half
        p.process(-10 * deg * 0.01, 0.0, 0.01, out)
        assertEquals(3.75f, out[0], 0.01f)
    }

    @Test
    fun accelerationBoostsFastMotionOnly() {
        val slow = proc(linear.copy(acceleration = 1f))
        slow.process(-10 * deg * 0.01, 0.0, 0.01, out) // 10 deg/s < 20 deg/s start
        assertEquals(5f, out[0], 0.01f)
        val fast = proc(linear.copy(acceleration = 1f))
        fast.process(-80 * deg * 0.01, 0.0, 0.01, out) // 80 deg/s -> factor 1 + (80-20)/60 = 2
        assertEquals(80f, out[0], 0.05f)
    }

    @Test
    fun biasIsSubtracted() {
        val p = proc(linear.copy(deadZoneDegPerSec = 0.1f))
        p.biasYaw = (2 * deg).toFloat()
        p.process(2 * deg * 0.01, 0.0, 0.01, out) // measured = bias -> no motion
        assertEquals(0f, out[0], 1e-4f)
    }

    @Test
    fun staleOrInvalidDtProducesNothing() {
        val p = proc(linear)
        p.process(1.0, 1.0, 0.5, out); assertEquals(0f, out[0]); assertEquals(0f, out[1])
        p.process(1.0, 1.0, 0.0, out); assertEquals(0f, out[0])
        p.process(1.0, 1.0, -1.0, out); assertEquals(0f, out[0])
    }

    @Test
    fun userLevelsMapToPhysicalUnits() {
        val s = MotionSettings.fromUserLevels(10, 40, 15, 30, invertX = true, invertY = false)
        assertEquals(PointerMapping.DIRECT, s.mapping)
        assertEquals(50f, s.pixelsPerDegree)
        assertEquals(0.4f, s.smoothing, 1e-6f)
        assertEquals(1.5f, s.deadZoneDegPerSec, 1e-6f)
        assertEquals(0.3f, s.acceleration, 1e-6f)
        val clamped = MotionSettings.fromUserLevels(99, 200, -5, 500, false, false)
        assertEquals(100f, clamped.pixelsPerDegree)
        assertEquals(0.9f, clamped.smoothing, 1e-6f)
        assertEquals(0f, clamped.deadZoneDegPerSec)
        assertEquals(1f, clamped.acceleration)
    }
}

class DeltaAccumulatorTest {
    private val out = IntArray(2)

    @Test
    fun keepsFractionalMotion() {
        val a = DeltaAccumulator()
        var sent = 0
        repeat(10) { a.add(0.3f, 0f); a.drain(out); sent += out[0] }
        assertEquals(3, sent) // 3.0 px total, nothing lost to truncation
    }

    @Test
    fun negativeTruncatesTowardZero() {
        val a = DeltaAccumulator()
        a.add(-1.7f, 0f); a.drain(out)
        assertEquals(-1, out[0])
        assertEquals(-0.7f, a.pendingX, 1e-5f)
    }

    @Test
    fun splitsIntoHidRange() {
        val a = DeltaAccumulator()
        a.add(300f, -300f)
        a.drain(out); assertEquals(127, out[0]); assertEquals(-127, out[1])
        a.drain(out); assertEquals(127, out[0]); assertEquals(-127, out[1])
        a.drain(out); assertEquals(46, out[0]); assertEquals(-46, out[1])
        a.drain(out); assertEquals(0, out[0]); assertEquals(0, out[1])
    }

    @Test
    fun backlogIsCapped() {
        val a = DeltaAccumulator(maxPendingPx = 500f)
        repeat(10_000) { a.add(100f, 100f) }
        assertEquals(500f, a.pendingX)
        assertEquals(500f, a.pendingY)
    }

    @Test
    fun clearDropsEverything() {
        val a = DeltaAccumulator()
        a.add(10.5f, -3f); a.clear(); a.drain(out)
        assertEquals(0, out[0]); assertEquals(0, out[1]); assertEquals(0f, a.pendingX)
    }

    @Test
    fun nanIsIgnored() {
        val a = DeltaAccumulator()
        a.add(Float.NaN, 1f); a.add(2f, 2f); a.drain(out)
        assertEquals(2, out[0]); assertEquals(2, out[1])
    }
}

class BiasEstimatorTest {
    @Test
    fun averagesWhenStill() {
        val e = BiasEstimator(minSamples = 5)
        repeat(10) { e.add(0.01, -0.02) }
        val r = e.result()
        assertEquals(CalibrationResult.Status.OK, r.status)
        assertEquals(0.01f, r.biasYaw, 1e-6f)
        assertEquals(-0.02f, r.biasPitch, 1e-6f)
    }

    @Test
    fun rejectsMovement() {
        val e = BiasEstimator(minSamples = 5)
        repeat(10) { e.add(0.0, 0.0) }
        e.add(0.5, 0.0) // ~29 deg/s
        assertEquals(CalibrationResult.Status.MOVED, e.result().status)
    }

    @Test
    fun rejectsTooFewSamples() {
        val e = BiasEstimator(minSamples = 20)
        repeat(3) { e.add(0.0, 0.0) }
        assertEquals(CalibrationResult.Status.TOO_FEW_SAMPLES, e.result().status)
    }
}
