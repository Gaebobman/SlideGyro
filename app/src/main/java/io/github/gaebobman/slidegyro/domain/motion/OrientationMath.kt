package io.github.gaebobman.slidegyro.domain.motion

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Unit quaternion (w, x, y, z).
 *
 * Android convention (TYPE_ROTATION_VECTOR / TYPE_GAME_ROTATION_VECTOR and
 * SensorManager.getQuaternionFromVector): q rotates a vector from the device frame
 * into the world (East-North-Up) frame, v_world = q * v_device * q^-1.
 */
data class Quaternion(val w: Double, val x: Double, val y: Double, val z: Double) {

    operator fun times(o: Quaternion) = Quaternion(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w
    )

    /** Inverse of a unit quaternion. */
    fun conjugate() = Quaternion(w, -x, -y, -z)

    fun normalized(): Quaternion {
        val n = sqrt(w * w + x * x + y * y + z * z)
        return if (n == 0.0) IDENTITY else Quaternion(w / n, x / n, y / n, z / n)
    }

    /** Rotates v by this quaternion; result written to out[0..2]. */
    fun rotate(vx: Double, vy: Double, vz: Double, out: DoubleArray) {
        // t = 2 * cross(q.xyz, v); v' = v + w*t + cross(q.xyz, t)
        val tx = 2 * (y * vz - z * vy)
        val ty = 2 * (z * vx - x * vz)
        val tz = 2 * (x * vy - y * vx)
        out[0] = vx + w * tx + (y * tz - z * ty)
        out[1] = vy + w * ty + (z * tx - x * tz)
        out[2] = vz + w * tz + (x * ty - y * tx)
    }

    fun rotate(v: DoubleArray, out: DoubleArray) = rotate(v[0], v[1], v[2], out)

    companion object {
        val IDENTITY = Quaternion(1.0, 0.0, 0.0, 0.0)

        fun fromAxisAngle(ax: Double, ay: Double, az: Double, angleRad: Double): Quaternion {
            val n = sqrt(ax * ax + ay * ay + az * az)
            val s = kotlin.math.sin(angleRad / 2) / n
            return Quaternion(kotlin.math.cos(angleRad / 2), ax * s, ay * s, az * s)
        }
    }
}

/**
 * Laser-pointer geometry: the cursor follows where a *beam axis* fixed to the phone points.
 *
 * The beam leaves the phone's top edge (device +Y) by default — that is how people picture
 * a phone used as a laser pointer (hardware test 2026-11-30: an automatic top/back choice
 * flipped between presses and swings stopped matching intent). The back (-Z) is optional.
 *
 *   horizontal = change of the beam's azimuth (about world up) — like a dot on a flat wall,
 *                not shrunk by elevation; only softened when the beam is near vertical
 *   vertical   = change of the beam's elevation
 *
 * Rolling the phone about the beam changes neither, so the result does not depend on how
 * the phone sits in the hand. (Hardware test 2026-11-30: decomposing into "rotation about
 * world up" + "rotation about the phone's width axis" moved diagonally when the phone was
 * held 5–30° twisted.)
 *
 * Sign convention of outputs: out[0] = +left (counter-clockwise seen from above),
 * out[1] = +up. Screen mapping happens in [MotionProcessor].
 */
/** Which phone axis the virtual beam leaves from. */
enum class BeamAxis { TOP_EDGE, BACK }

object OrientationMath {

    val AXIS_TOP: DoubleArray get() = doubleArrayOf(0.0, 1.0, 0.0)
    val AXIS_BACK: DoubleArray get() = doubleArrayOf(0.0, 0.0, -1.0)

    /** Below this cos(elevation) the azimuth is ill-defined (beam almost vertical). */
    private const val MIN_HORIZONTAL = 1e-3

    /** Horizontal output fades out linearly below this cos(elevation) (beam steeper than ~73°). */
    private const val FADE_HORIZONTAL = 0.3

    private fun fade(h: Double) = (h / FADE_HORIZONTAL).coerceIn(0.0, 1.0)

    fun axisOf(beam: BeamAxis): DoubleArray = when (beam) {
        BeamAxis.TOP_EDGE -> AXIS_TOP
        BeamAxis.BACK -> AXIS_BACK
    }

    /**
     * Beam motion between two orientations. out[0] = horizontal (rad, +left), out[1] = vertical (rad, +up).
     */
    fun pointingDelta(
        prev: Quaternion,
        cur: Quaternion,
        axis: DoubleArray,
        out: DoubleArray,
        a: DoubleArray = DoubleArray(3),
        b: DoubleArray = DoubleArray(3)
    ) {
        prev.rotate(axis, a)
        cur.rotate(axis, b)
        val hA = sqrt(a[0] * a[0] + a[1] * a[1])
        val hB = sqrt(b[0] * b[0] + b[1] * b[1])
        val elA = asin(a[2].coerceIn(-1.0, 1.0))
        val elB = asin(b[2].coerceIn(-1.0, 1.0))
        out[1] = elB - elA
        if (hA < MIN_HORIZONTAL || hB < MIN_HORIZONTAL) {
            out[0] = 0.0
            return
        }
        var dAz = atan2(b[1], b[0]) - atan2(a[1], a[0]) // counter-clockwise (= left) positive
        if (dAz > PI) dAz -= 2 * PI
        if (dAz < -PI) dAz += 2 * PI
        out[0] = dAz * fade(hB)
    }

    /**
     * Gyroscope fallback: rates of the same quantities from body angular velocity (rad/s)
     * and gravity "up" (device frame). out[0] = horizontal rate (+left), out[1] = vertical rate (+up).
     */
    fun projectGyro(
        wx: Double, wy: Double, wz: Double,
        gx: Double, gy: Double, gz: Double,
        axis: DoubleArray,
        out: DoubleArray
    ) {
        val gn = sqrt(gx * gx + gy * gy + gz * gz)
        if (gn < 1e-6) {
            // No gravity estimate: assume the beam is horizontal and the phone level.
            out[0] = if (axis[2] != 0.0) wy else wz
            out[1] = wx
            return
        }
        val ux = gx / gn; val uy = gy / gn; val uz = gz / gn
        val dx = axis[0]; val dy = axis[1]; val dz = axis[2]
        // d' = w x d  (beam velocity; dot products are frame-invariant)
        val px = wy * dz - wz * dy
        val py = wz * dx - wx * dz
        val pz = wx * dy - wy * dx
        val du = dx * ux + dy * uy + dz * uz
        val c2 = 1 - du * du
        if (c2 < MIN_HORIZONTAL * MIN_HORIZONTAL) {
            out[0] = 0.0; out[1] = 0.0
            return
        }
        val c = sqrt(c2)
        out[1] = (px * ux + py * uy + pz * uz) / c
        // h = d - (d.u)u ; azimuth rate (ccw) = ((u x h) . d') / |h|^2 ; horizontal = that * cos(el)
        val hx = dx - du * ux; val hy = dy - du * uy; val hz = dz - du * uz
        val cx = uy * hz - uz * hy
        val cy = uz * hx - ux * hz
        val cz = ux * hy - uy * hx
        out[0] = (cx * px + cy * py + cz * pz) / c2 * fade(c)
    }
}
