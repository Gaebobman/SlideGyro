package io.github.gaebobman.slidegyro.domain.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/** How hand rotation becomes cursor motion. */
enum class PointerMapping {
    /**
     * Cursor offset follows the angle turned since the press, 1:1 and linear. Turning back
     * returns the cursor to where it started. Only a tiny position hold band (hysteresis)
     * and smoothing fight jitter; no motion is thrown away. (Default since hardware test
     * 2026-11-30: velocity dead zone + acceleration made slow aiming feel "stuck".)
     */
    DIRECT,
    /** Velocity based: dead zone on angular speed + non-linear acceleration (mouse-like). */
    ACCELERATED
}

/**
 * User-facing motion tuning, already converted to physical units.
 *
 * @param pixelsPerDegree  cursor pixels per degree of hand rotation (before acceleration)
 * @param smoothing        0 = no filtering, 0.95 = heavy. EMA weight kept from the previous value.
 * @param deadZoneDegPerSec angular speed below which no motion is produced (drift/tremor guard)
 * @param acceleration     0 = linear, 1 = up to 3x gain on fast flicks
 */
data class MotionSettings(
    val mapping: PointerMapping = PointerMapping.DIRECT,
    /** DIRECT only: hysteresis band in degrees; cursor holds until the angle leaves it. */
    val holdBandDeg: Float = 0.08f,
    val pixelsPerDegree: Float = 50f,
    val smoothing: Float = 0.4f,
    val deadZoneDegPerSec: Float = 1.0f,
    val acceleration: Float = 0.3f,
    val invertX: Boolean = false,
    val invertY: Boolean = false
) {
    companion object {
        val DEFAULT = MotionSettings()

        /** Maps the settings-screen integer controls to physical units. */
        fun fromUserLevels(
            sensitivityLevel: Int,      // 1..20
            smoothingPercent: Int,      // 0..90
            deadZoneTenthsDeg: Int,     // 0..50  (0.0..5.0 deg/s)
            accelerationPercent: Int,   // 0..100
            invertX: Boolean,
            invertY: Boolean,
            mapping: PointerMapping = PointerMapping.DIRECT
        ) = MotionSettings(
            mapping = mapping,
            pixelsPerDegree = sensitivityLevel.coerceIn(1, 20) * 5f,
            smoothing = smoothingPercent.coerceIn(0, 90) / 100f,
            deadZoneDegPerSec = deadZoneTenthsDeg.coerceIn(0, 50) / 10f,
            acceleration = accelerationPercent.coerceIn(0, 100) / 100f,
            invertX = invertX,
            invertY = invertY
        )
    }
}

/**
 * Converts angular deltas into cursor pixel deltas.
 *
 * Order (docs/architecture.md, "Motion pipeline"):
 *   orientation delta -> bias removal -> low-pass (EMA on angular rate) -> dead zone
 *   -> sensitivity -> non-linear acceleration -> axis mapping/inversion.
 * Fractional accumulation and HID range handling are done by [DeltaAccumulator].
 *
 * Not thread-safe: call [process] from one thread (the sensor thread) and [reset] only
 * while that thread is not delivering samples.
 */
class MotionProcessor(settings: MotionSettings = MotionSettings.DEFAULT) {

    @Volatile var settings: MotionSettings = settings

    /** Gyro bias in rad/s (yaw, pitch), measured by calibration. */
    @Volatile var biasYaw: Float = 0f
    @Volatile var biasPitch: Float = 0f

    private var fYaw = 0.0
    private var fPitch = 0.0
    private var initialized = false

    // DIRECT mapping state (radians since reset)
    private var sumYaw = 0.0
    private var sumPitch = 0.0
    private var heldYaw = 0.0
    private var heldPitch = 0.0

    fun reset() {
        fYaw = 0.0
        fPitch = 0.0
        initialized = false
        sumYaw = 0.0
        sumPitch = 0.0
        heldYaw = 0.0
        heldPitch = 0.0
    }

    /**
     * @param yawRad   rotation about world up since the previous sample (+ = left)
     * @param pitchRad rotation about the pitch axis since the previous sample (+ = up)
     * @param dtSec    time since the previous sample
     * @param out      out[0] = dx px (+ = right), out[1] = dy px (+ = down)
     */
    fun process(yawRad: Double, pitchRad: Double, dtSec: Double, out: FloatArray) {
        out[0] = 0f
        out[1] = 0f
        // Sample gaps (sensor paused, thread stalled) would turn into a jump: drop them.
        val s = settings
        if (s.mapping == PointerMapping.DIRECT) return processDirect(s, yawRad, pitchRad, dtSec, out)
        if (dtSec <= 0.0 || dtSec > MAX_DT_SEC) return

        val yawRate = yawRad / dtSec - biasYaw
        val pitchRate = pitchRad / dtSec - biasPitch

        val keep = s.smoothing.coerceIn(0f, 0.95f).toDouble()
        if (!initialized) {
            fYaw = yawRate
            fPitch = pitchRate
            initialized = true
        } else {
            fYaw += (1 - keep) * (yawRate - fYaw)
            fPitch += (1 - keep) * (pitchRate - fPitch)
        }

        val speed = sqrt(fYaw * fYaw + fPitch * fPitch)
        val dz = s.deadZoneDegPerSec.coerceAtLeast(0f) * DEG_TO_RAD
        if (speed <= dz || speed == 0.0) return
        // Scaled radial dead zone: output starts from 0 at the threshold instead of jumping.
        val scale = (speed - dz) / speed
        val effSpeedDeg = (speed - dz) * RAD_TO_DEG

        val gainPerRad = s.pixelsPerDegree * RAD_TO_DEG
        val accel = 1.0 + s.acceleration.coerceIn(0f, 1f) *
            ((effSpeedDeg - ACCEL_START_DEG_PER_SEC) / ACCEL_RANGE_DEG_PER_SEC).coerceIn(0.0, 2.0)

        val k = scale * dtSec * gainPerRad * accel
        // +yaw (turn left) -> cursor left; +pitch (tilt up) -> cursor up (negative screen Y)
        var dx = -fYaw * k
        var dy = -fPitch * k
        if (s.invertX) dx = -dx
        if (s.invertY) dy = -dy
        out[0] = dx.toFloat()
        out[1] = dy.toFloat()
    }

    /**
     * Displacement mapping: integrate the angle since reset, low-pass it, pass it through a
     * small hysteresis band, and emit the change of that held angle as pixels.
     */
    private fun processDirect(s: MotionSettings, yawRad: Double, pitchRad: Double, dtSec: Double, out: FloatArray) {
        // The angle delta itself is valid even after a gap; dt is only needed for bias removal.
        if (dtSec <= 0.0 || dtSec > MAX_DIRECT_DT_SEC) return
        sumYaw += yawRad - biasYaw * dtSec
        sumPitch += pitchRad - biasPitch * dtSec

        val keep = s.smoothing.coerceIn(0f, 0.95f).toDouble()
        if (!initialized) {
            fYaw = sumYaw
            fPitch = sumPitch
            initialized = true
        } else {
            fYaw += (1 - keep) * (sumYaw - fYaw)
            fPitch += (1 - keep) * (sumPitch - fPitch)
        }

        val band = s.holdBandDeg.coerceAtLeast(0f) * DEG_TO_RAD
        val ex = fYaw - heldYaw
        val ey = fPitch - heldPitch
        val dist = sqrt(ex * ex + ey * ey)
        if (dist <= band || dist == 0.0) return
        val k = (dist - band) / dist
        val stepYaw = ex * k
        val stepPitch = ey * k
        heldYaw += stepYaw
        heldPitch += stepPitch

        val gainPerRad = s.pixelsPerDegree * RAD_TO_DEG
        var dx = -stepYaw * gainPerRad
        var dy = -stepPitch * gainPerRad
        if (s.invertX) dx = -dx
        if (s.invertY) dy = -dy
        out[0] = dx.toFloat()
        out[1] = dy.toFloat()
    }

    companion object {
        const val MAX_DIRECT_DT_SEC = 0.5
        const val MAX_DT_SEC = 0.1
        const val ACCEL_START_DEG_PER_SEC = 20.0
        const val ACCEL_RANGE_DEG_PER_SEC = 60.0
        const val DEG_TO_RAD = PI / 180.0
        const val RAD_TO_DEG = 180.0 / PI
    }
}

/**
 * Thread-safe sub-pixel accumulator between the sensor thread (producer) and the HID
 * report ticker (consumer). Keeps fractional motion, caps the backlog so a stalled
 * consumer can't build an unbounded queue, and splits output into HID-sized chunks.
 */
class DeltaAccumulator(
    private val maxPendingPx: Float = 1024f,
    private val maxPerReport: Int = 127
) {
    private var x = 0f
    private var y = 0f

    @Synchronized
    fun add(dx: Float, dy: Float) {
        if (dx.isNaN() || dy.isNaN()) return
        x = (x + dx).coerceIn(-maxPendingPx, maxPendingPx)
        y = (y + dy).coerceIn(-maxPendingPx, maxPendingPx)
    }

    /** Moves the whole-pixel part (clamped to one report) into out; keeps the rest. */
    @Synchronized
    fun drain(out: IntArray) {
        val ix = x.toInt().coerceIn(-maxPerReport, maxPerReport) // toInt truncates toward 0
        val iy = y.toInt().coerceIn(-maxPerReport, maxPerReport)
        x -= ix
        y -= iy
        out[0] = ix
        out[1] = iy
    }

    @Synchronized
    fun clear() {
        x = 0f
        y = 0f
    }

    @get:Synchronized val pendingX: Float get() = x
    @get:Synchronized val pendingY: Float get() = y
}

/** Result of a stationary bias measurement. Rates in rad/s. */
data class CalibrationResult(
    val status: Status,
    val samples: Int = 0,
    val biasYaw: Float = 0f,
    val biasPitch: Float = 0f
) {
    enum class Status { OK, MOVED, TOO_FEW_SAMPLES, MOTION_UNAVAILABLE, BUSY, NOT_SUPPORTED_WHILE_TRACKING }
    val ok: Boolean get() = status == Status.OK
}

/** Averages angular rate while the phone is held still. */
class BiasEstimator(
    private val minSamples: Int = 20,
    private val maxRateDegPerSec: Double = 6.0
) {
    private var n = 0
    private var sumYaw = 0.0
    private var sumPitch = 0.0
    private var maxAbs = 0.0

    @Synchronized
    fun add(yawRate: Double, pitchRate: Double) {
        n++
        sumYaw += yawRate
        sumPitch += pitchRate
        maxAbs = maxOf(maxAbs, abs(yawRate), abs(pitchRate))
    }

    @Synchronized
    fun result(): CalibrationResult = when {
        n < minSamples -> CalibrationResult(CalibrationResult.Status.TOO_FEW_SAMPLES, n)
        maxAbs * MotionProcessor.RAD_TO_DEG > maxRateDegPerSec -> CalibrationResult(CalibrationResult.Status.MOVED, n)
        else -> CalibrationResult(CalibrationResult.Status.OK, n, (sumYaw / n).toFloat(), (sumPitch / n).toFloat())
    }
}
