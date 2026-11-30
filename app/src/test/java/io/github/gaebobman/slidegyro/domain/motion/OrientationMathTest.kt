package io.github.gaebobman.slidegyro.domain.motion

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

class OrientationMathTest {

    private val eps = 1e-6
    private val out = DoubleArray(2)
    private val v = DoubleArray(3)

    /** Phone flat, screen up, top edge pointing north (identity in ENU). */
    private val flat = Quaternion.IDENTITY

    @Test
    fun rotateMatchesAxisAngle() {
        Quaternion.fromAxisAngle(0.0, 0.0, 1.0, PI / 2).rotate(1.0, 0.0, 0.0, v)
        assertEquals(0.0, v[0], eps); assertEquals(1.0, v[1], eps); assertEquals(0.0, v[2], eps)
    }

    @Test
    fun turningLeftIsPositiveYaw() {
        val cur = Quaternion.fromAxisAngle(0.0, 0.0, 1.0, 0.1) * flat
        OrientationMath.yawPitchDelta(flat, cur, out)
        assertEquals(0.1, out[0], eps)
        assertEquals(0.0, out[1], eps)
    }

    @Test
    fun tiltingTopUpIsPositivePitch() {
        // world-frame rotation about East (+X) tilts north-pointing top edge upward
        val cur = Quaternion.fromAxisAngle(1.0, 0.0, 0.0, 0.05) * flat
        OrientationMath.yawPitchDelta(flat, cur, out)
        assertEquals(0.0, out[0], eps)
        assertEquals(0.05, out[1], 1e-4)
    }

    @Test
    fun yawIsIndependentOfRollGrip() {
        // Phone rolled 70 deg about its own pointing axis (+Y): yaw must still be yaw.
        val rolled = Quaternion.fromAxisAngle(0.0, 1.0, 0.0, 70 * PI / 180)
        val cur = Quaternion.fromAxisAngle(0.0, 0.0, 1.0, -0.08) * rolled
        OrientationMath.yawPitchDelta(rolled, cur, out)
        assertEquals(-0.08, out[0], eps)
        assertEquals(0.0, out[1], 1e-4)
    }

    @Test
    fun pitchFallsBackToDeviceXWhenPointingUp() {
        // Phone upright (top edge to the sky): rotate 90 deg about +X.
        val upright = Quaternion.fromAxisAngle(1.0, 0.0, 0.0, PI / 2)
        val cur = Quaternion.fromAxisAngle(1.0, 0.0, 0.0, 0.03) * upright
        OrientationMath.yawPitchDelta(upright, cur, out)
        assertEquals(0.03, out[1], 1e-4)
    }

    @Test
    fun noRotationGivesZero() {
        val q = Quaternion.fromAxisAngle(0.3, -0.2, 0.9, 1.1)
        OrientationMath.yawPitchDelta(q, q, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    @Test
    fun quaternionSignFlipIsSameOrientation() {
        val q = Quaternion.fromAxisAngle(0.0, 0.0, 1.0, 0.2)
        val neg = Quaternion(-q.w, -q.x, -q.y, -q.z)
        OrientationMath.yawPitchDelta(q, neg, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    /**
     * Gyro fallback must agree with the fused path: for a random grip and a small
     * body-frame rotation w*dt, project with gravity-in-device-frame and compare.
     */
    @Test
    fun gyroProjectionAgreesWithQuaternionPath() {
        val rnd = Random(42)
        repeat(200) {
            val grip = Quaternion.fromAxisAngle(rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.2, 1.2))
            // keep pointing axis away from vertical so both paths use the primary pitch axis
            grip.rotate(0.0, 1.0, 0.0, v)
            if (kotlin.math.hypot(v[0], v[1]) < 0.4) return@repeat
            val wx = rnd.nextDouble(-1.0, 1.0); val wy = rnd.nextDouble(-1.0, 1.0); val wz = rnd.nextDouble(-1.0, 1.0)
            val dt = 0.001
            val bodyStep = Quaternion.fromAxisAngle(wx, wy, wz, kotlin.math.sqrt(wx * wx + wy * wy + wz * wz) * dt)
            val cur = grip * bodyStep
            OrientationMath.yawPitchDelta(grip, cur, out)
            val qYaw = out[0] / dt; val qPitch = out[1] / dt
            // gravity "up" expressed in device frame = conj(grip) * (0,0,1)
            grip.conjugate().rotate(0.0, 0.0, 1.0, v)
            OrientationMath.projectGyro(wx, wy, wz, v[0], v[1], v[2], out)
            assertEquals(qYaw, out[0], 2e-3)
            assertEquals(qPitch, out[1], 2e-3)
        }
    }

    @Test
    fun gyroWithoutGravityAssumesFlatGrip() {
        OrientationMath.projectGyro(0.1, 0.2, 0.3, 0.0, 0.0, 0.0, out)
        assertEquals(0.3, out[0], eps); assertEquals(0.1, out[1], eps)
    }
}
