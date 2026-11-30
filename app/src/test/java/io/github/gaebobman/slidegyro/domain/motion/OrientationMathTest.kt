package io.github.gaebobman.slidegyro.domain.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.random.Random

class OrientationMathTest {

    private val eps = 1e-6
    private val out = DoubleArray(2)
    private val v = DoubleArray(3)
    private val deg = PI / 180

    /** Phone flat, screen up, top edge pointing north (identity in ENU). */
    private val flat = Quaternion.IDENTITY
    /** Phone upright, screen toward the user (south), back toward the screen (north). */
    private val upright = Quaternion.fromAxisAngle(1.0, 0.0, 0.0, PI / 2)

    private fun worldRot(ax: Double, ay: Double, az: Double, a: Double, q: Quaternion) =
        Quaternion.fromAxisAngle(ax, ay, az, a) * q

    @Test
    fun rotateMatchesAxisAngle() {
        Quaternion.fromAxisAngle(0.0, 0.0, 1.0, PI / 2).rotate(1.0, 0.0, 0.0, v)
        assertEquals(0.0, v[0], eps); assertEquals(1.0, v[1], eps); assertEquals(0.0, v[2], eps)
    }

    @Test
    fun turningLeftIsPositiveHorizontal() {
        OrientationMath.pointingDelta(flat, worldRot(0.0, 0.0, 1.0, 0.1, flat), OrientationMath.AXIS_TOP, out)
        assertEquals(0.1, out[0], eps); assertEquals(0.0, out[1], eps)
        OrientationMath.pointingDelta(upright, worldRot(0.0, 0.0, 1.0, 0.1, upright), OrientationMath.AXIS_BACK, out)
        assertEquals(0.1, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    @Test
    fun aimingUpIsPositiveVertical() {
        OrientationMath.pointingDelta(flat, worldRot(1.0, 0.0, 0.0, 0.05, flat), OrientationMath.AXIS_TOP, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.05, out[1], eps)
        OrientationMath.pointingDelta(upright, worldRot(1.0, 0.0, 0.0, 0.05, upright), OrientationMath.AXIS_BACK, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.05, out[1], eps)
    }

    /**
     * Regression (hardware test): the same aiming motion must give the same result whether the
     * phone is held straight, twisted 5 deg or 30 deg in the hand. Twist = roll about the beam.
     */
    @Test
    fun resultIndependentOfTwistInHand() {
        val beamNorth = doubleArrayOf(0.0, 1.0, 0.0)
        for (twist in listOf(0.0, 5.0, 30.0, -30.0, 60.0)) {
            for (lean in listOf(0.0, -20.0, 15.0)) {
                // hold upright, twist about the beam (world north), lean beam up/down
                val grip = worldRot(1.0, 0.0, 0.0, lean * deg, worldRot(0.0, 1.0, 0.0, twist * deg, upright))
                val axis = OrientationMath.AXIS_BACK
                // aim right by 3 deg (about world up) -> purely horizontal
                OrientationMath.pointingDelta(grip, worldRot(0.0, 0.0, 1.0, -3 * deg, grip), axis, out)
                assertEquals("twist $twist lean $lean h", -3 * deg, out[0], 1e-4)
                assertEquals("twist $twist lean $lean v", 0.0, out[1], 1e-4)
                // aim up by 2 deg (about the horizontal axis perpendicular to the beam)
                grip.rotate(axis, v)
                val h = kotlin.math.hypot(v[0], v[1])
                val rightX = v[1] / h; val rightY = -v[0] / h // beam x up
                OrientationMath.pointingDelta(grip, worldRot(rightX, rightY, 0.0, 2 * deg, grip), axis, out)
                assertEquals("twist $twist lean $lean h2", 0.0, out[0], 1e-4)
                assertEquals("twist $twist lean $lean v2", 2 * deg, out[1], 1e-4)
                assertTrue(beamNorth.isNotEmpty())
            }
        }
    }

    /** Laser-pointer grip: beam from the top edge, phone raised 0-45 deg and twisted. Swings map 1:1. */
    @Test
    fun topEdgeSwingIndependentOfRaiseAndTwist() {
        for (raise in listOf(0.0, 20.0, 45.0)) for (twist in listOf(0.0, 15.0, -40.0, 90.0)) {
            // flat phone, top edge north; twist about the beam (north), then raise the beam
            val grip = worldRot(1.0, 0.0, 0.0, raise * deg, worldRot(0.0, 1.0, 0.0, twist * deg, flat))
            val axis = OrientationMath.AXIS_TOP
            OrientationMath.pointingDelta(grip, worldRot(0.0, 0.0, 1.0, 4 * deg, grip), axis, out)
            assertEquals("raise $raise twist $twist h", 4 * deg, out[0], 1e-4) // same swing at any raise
            assertEquals("raise $raise twist $twist v", 0.0, out[1], 1e-4)
            OrientationMath.pointingDelta(grip, worldRot(1.0, 0.0, 0.0, 3 * deg, grip), axis, out)
            assertEquals("raise $raise twist $twist v2", 3 * deg, out[1], 1e-4)
            assertEquals("raise $raise twist $twist h2", 0.0, out[0], 1e-4)
        }
    }

    @Test
    fun horizontalFadesOnlyNearVertical() {
        val steep = worldRot(1.0, 0.0, 0.0, 80 * deg, flat) // top edge 80 deg up: cos = 0.17 < 0.3
        OrientationMath.pointingDelta(steep, worldRot(0.0, 0.0, 1.0, 4 * deg, steep), OrientationMath.AXIS_TOP, out)
        assertTrue(out[0] in 0.0..(4 * deg * 0.6))
    }

    @Test
    fun rollAboutBeamIsIgnored() {
        val axis = OrientationMath.AXIS_BACK
        // beam points north for upright; roll = rotation about world north
        OrientationMath.pointingDelta(upright, worldRot(0.0, 1.0, 0.0, 0.4, upright), axis, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    @Test
    fun noRotationGivesZero() {
        val q = Quaternion.fromAxisAngle(0.3, -0.2, 0.9, 1.1)
        OrientationMath.pointingDelta(q, q, OrientationMath.AXIS_TOP, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    @Test
    fun quaternionSignFlipIsSameOrientation() {
        val q = Quaternion.fromAxisAngle(0.0, 0.0, 1.0, 0.2)
        val neg = Quaternion(-q.w, -q.x, -q.y, -q.z)
        OrientationMath.pointingDelta(q, neg, OrientationMath.AXIS_TOP, out)
        assertEquals(0.0, out[0], eps); assertEquals(0.0, out[1], eps)
    }

    @Test
    fun azimuthWrapsAcrossSouth() {
        val a = worldRot(0.0, 0.0, 1.0, 179 * deg, flat)
        val b = worldRot(0.0, 0.0, 1.0, -179 * deg, flat)
        OrientationMath.pointingDelta(a, b, OrientationMath.AXIS_TOP, out)
        assertEquals(2 * deg, out[0], 1e-6)
    }

    /** Gyro fallback must agree with the fused path for random grips and rotations. */
    @Test
    fun gyroProjectionAgreesWithQuaternionPath() {
        val rnd = Random(42)
        var checked = 0
        repeat(300) {
            val grip = Quaternion.fromAxisAngle(rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.0, 1.0), rnd.nextDouble(-1.5, 1.5))
            val axis = if (rnd.nextBoolean()) OrientationMath.AXIS_TOP else OrientationMath.AXIS_BACK
            grip.rotate(axis, v)
            if (kotlin.math.hypot(v[0], v[1]) < 0.3) return@repeat // keep away from vertical beams
            val wx = rnd.nextDouble(-1.0, 1.0); val wy = rnd.nextDouble(-1.0, 1.0); val wz = rnd.nextDouble(-1.0, 1.0)
            val dt = 1e-5
            val bodyStep = Quaternion.fromAxisAngle(wx, wy, wz, kotlin.math.sqrt(wx * wx + wy * wy + wz * wz) * dt)
            OrientationMath.pointingDelta(grip, grip * bodyStep, axis, out)
            val qh = out[0] / dt; val qv = out[1] / dt
            grip.conjugate().rotate(0.0, 0.0, 1.0, v) // gravity "up" in device frame
            OrientationMath.projectGyro(wx, wy, wz, v[0], v[1], v[2], axis, out)
            assertEquals(qh, out[0], 1e-3)
            assertEquals(qv, out[1], 1e-3)
            checked++
        }
        assertTrue(checked > 100)
    }
}
