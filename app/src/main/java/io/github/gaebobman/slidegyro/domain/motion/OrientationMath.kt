package io.github.gaebobman.slidegyro.domain.motion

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
 * Converts device rotation into presenter yaw/pitch.
 *
 * Grip model: the top edge of the phone (device +Y) points at the screen, like a laser
 * pointer. Yaw is rotation about world "up"; pitch is rotation about the horizontal axis
 * perpendicular to the pointing direction. Both are independent of how the phone is
 * rolled in the hand. If the phone points (almost) straight up or down, the pitch axis
 * falls back to device +X.
 *
 * Sign convention: +yaw = turning left (counter-clockwise seen from above),
 * +pitch = tilting the top edge up. Mapping to screen pixels happens in [MotionProcessor].
 */
object OrientationMath {

    /** |horizontal component of the pointing axis| below which pitch falls back to device X. */
    private const val DEGENERATE_HORIZONTAL = 0.25

    /**
     * World-frame relative rotation from [prev] to [cur]:
     *   q_delta(world) = q_cur * q_prev^-1   (equivalently q_prev * (q_prev^-1 * q_cur) * q_prev^-1,
     *   i.e. the body-frame delta inverse(q_prev) * q_cur expressed in world coordinates).
     * out[0] = yaw (rad), out[1] = pitch (rad).
     */
    fun yawPitchDelta(prev: Quaternion, cur: Quaternion, out: DoubleArray, scratch: DoubleArray = DoubleArray(3)) {
        var d = cur * prev.conjugate()
        if (d.w < 0) d = Quaternion(-d.w, -d.x, -d.y, -d.z) // shortest arc
        val vn = sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        val k = if (vn < 1e-9) 2.0 else 2.0 * atan2(vn, d.w) / vn
        val rx = d.x * k
        val ry = d.y * k
        val rz = d.z * k

        // yaw: component about world up (0,0,1)
        out[0] = rz

        // pitch axis: pointing x up = (p.y, -p.x, 0)
        cur.rotate(0.0, 1.0, 0.0, scratch)
        val px = scratch[0]
        val py = scratch[1]
        val h = sqrt(px * px + py * py)
        if (h >= DEGENERATE_HORIZONTAL) {
            out[1] = (rx * py - ry * px) / h
        } else {
            cur.rotate(1.0, 0.0, 0.0, scratch)
            out[1] = rx * scratch[0] + ry * scratch[1] + rz * scratch[2]
        }
    }

    /**
     * Gyroscope fallback: project body angular velocity (rad/s, device frame) onto the
     * same yaw/pitch axes, using the gravity direction measured by the accelerometer
     * (device frame, pointing up when the phone is at rest).
     * out[0] = yaw rate, out[1] = pitch rate (rad/s).
     */
    fun projectGyro(
        wx: Double, wy: Double, wz: Double,
        gx: Double, gy: Double, gz: Double,
        out: DoubleArray
    ) {
        val gn = sqrt(gx * gx + gy * gy + gz * gz)
        if (gn < 1e-6) {
            // No gravity estimate: assume the phone is held flat, screen up.
            out[0] = wz
            out[1] = wx
            return
        }
        val ux = gx / gn
        val uy = gy / gn
        val uz = gz / gn
        out[0] = wx * ux + wy * uy + wz * uz
        // right = (0,1,0) x up = (uz, 0, -ux)
        val h = sqrt(uz * uz + ux * ux)
        out[1] = if (h >= DEGENERATE_HORIZONTAL) (wx * uz - wz * ux) / h else wx
    }
}
