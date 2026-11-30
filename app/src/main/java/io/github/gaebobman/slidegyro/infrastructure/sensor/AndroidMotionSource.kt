package io.github.gaebobman.slidegyro.infrastructure.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.gaebobman.slidegyro.domain.motion.BeamAxis
import io.github.gaebobman.slidegyro.domain.motion.OrientationMath
import io.github.gaebobman.slidegyro.domain.motion.Quaternion
import io.github.gaebobman.slidegyro.domain.session.AngularDeltaSink
import io.github.gaebobman.slidegyro.domain.session.MotionSource
import io.github.gaebobman.slidegyro.domain.session.MotionSourceKind
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Motion source with runtime sensor selection:
 *   1. TYPE_GAME_ROTATION_VECTOR (gyro + accel fusion, no magnetometer)
 *   2. TYPE_ROTATION_VECTOR      (adds magnetometer; can jump near metal/magnets)
 *   3. TYPE_GYROSCOPE + TYPE_ACCELEROMETER (own gravity projection)
 *   4. NONE -> presenter falls back to the touchpad
 *
 * Sensors are registered only while tracking, on a private HandlerThread, so the UI
 * thread is never blocked and nothing runs when the presenter is idle.
 */
@Singleton
class AndroidMotionSource @Inject constructor(
    @ApplicationContext context: Context
) : MotionSource {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gameRv = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val rv = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gyro = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    override val kind: MotionSourceKind = when {
        gameRv != null -> MotionSourceKind.GAME_ROTATION_VECTOR
        rv != null -> MotionSourceKind.ROTATION_VECTOR
        gyro != null -> MotionSourceKind.GYROSCOPE
        else -> MotionSourceKind.NONE
    }

    /** Beam axis for the next start(); set from settings. */
    @Volatile override var beamAxis: BeamAxis = BeamAxis.TOP_EDGE

    private var thread: HandlerThread? = null
    private var listener: SensorEventListener? = null

    @Synchronized
    override fun start(sink: AngularDeltaSink): Boolean {
        stopLocked()
        val sm = sensorManager ?: return false
        val primary = when (kind) {
            MotionSourceKind.GAME_ROTATION_VECTOR -> gameRv
            MotionSourceKind.ROTATION_VECTOR -> rv
            MotionSourceKind.GYROSCOPE -> gyro
            MotionSourceKind.NONE -> null
        } ?: return false

        val t = HandlerThread("slidegyro-motion").also { it.start() }
        val handler = Handler(t.looper)
        val l: SensorEventListener =
            if (kind == MotionSourceKind.GYROSCOPE) GyroListener(sink, OrientationMath.axisOf(beamAxis))
            else RotationVectorListener(sink, OrientationMath.axisOf(beamAxis))
        val ok = sm.registerListener(l, primary, SAMPLING_PERIOD_US, handler)
        if (!ok) {
            t.quitSafely()
            return false
        }
        if (kind == MotionSourceKind.GYROSCOPE && accel != null) {
            sm.registerListener(l, accel, SAMPLING_PERIOD_US, handler)
        }
        thread = t
        listener = l
        return true
    }

    @Synchronized
    override fun stop() = stopLocked()

    private fun stopLocked() {
        listener?.let { sensorManager?.unregisterListener(it) }
        listener = null
        thread?.quitSafely()
        thread = null
    }

    /** Relative rotation between consecutive fused orientation samples. */
    private class RotationVectorListener(
        private val sink: AngularDeltaSink,
        private val axis: DoubleArray
    ) : SensorEventListener {
        private val q = FloatArray(4)
        private var prev: Quaternion? = null
        private var prevTs = 0L
        private val out = DoubleArray(2)
        private val sa = DoubleArray(3)
        private val sb = DoubleArray(3)

        override fun onSensorChanged(event: SensorEvent) {
            // Returns (w, x, y, z); handles 3- and 4-element value arrays.
            SensorManager.getQuaternionFromVector(q, event.values)
            val cur = Quaternion(q[0].toDouble(), q[1].toDouble(), q[2].toDouble(), q[3].toDouble()).normalized()
            val p = prev
            val ts = event.timestamp
            prev = cur
            if (p == null) {
                prevTs = ts // first sample = reference orientation, no motion
                return
            }
            val dt = (ts - prevTs) / 1e9
            prevTs = ts
            OrientationMath.pointingDelta(p, cur, axis, out, sa, sb)
            sink.onAngularDelta(out[0], out[1], dt)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** Raw gyro integrated over dt and projected with a low-passed gravity vector. */
    private class GyroListener(
        private val sink: AngularDeltaSink,
        private val axis: DoubleArray
    ) : SensorEventListener {
        private val gravity = DoubleArray(3)
        private var haveGravity = false
        private var prevTs = 0L
        private val out = DoubleArray(2)

        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    val v = event.values
                    if (!haveGravity) {
                        gravity[0] = v[0].toDouble(); gravity[1] = v[1].toDouble(); gravity[2] = v[2].toDouble()
                        haveGravity = true
                    } else {
                        for (i in 0..2) gravity[i] += GRAVITY_ALPHA * (v[i] - gravity[i])
                    }
                }
                Sensor.TYPE_GYROSCOPE -> {
                    val ts = event.timestamp
                    if (prevTs == 0L) {
                        prevTs = ts
                        return
                    }
                    val dt = (ts - prevTs) / 1e9
                    prevTs = ts
                    val v = event.values
                    val ax = axis
                    if (haveGravity) {
                        OrientationMath.projectGyro(
                            v[0].toDouble(), v[1].toDouble(), v[2].toDouble(),
                            gravity[0], gravity[1], gravity[2], ax, out
                        )
                    } else {
                        OrientationMath.projectGyro(
                            v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), 0.0, 0.0, 0.0, ax, out
                        )
                    }
                    sink.onAngularDelta(out[0] * dt, out[1] * dt, dt)
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        private companion object {
            const val GRAVITY_ALPHA = 0.1
        }
    }

    private companion object {
        /** 100 Hz request; actual rate is device-dependent (docs/compatibility.md). */
        const val SAMPLING_PERIOD_US = 10_000
    }
}
