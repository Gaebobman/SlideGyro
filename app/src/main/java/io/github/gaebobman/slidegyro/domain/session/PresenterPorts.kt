package io.github.gaebobman.slidegyro.domain.session

import io.github.gaebobman.slidegyro.domain.model.KeyChord

/**
 * Output port to the host. Implemented over BluetoothHidDevice in
 * infrastructure.hid.HidPresenterOutput and by fakes in tests.
 *
 * A `true` result only means the local Bluetooth stack accepted every report;
 * HID is one-way, so it never proves the presentation app reacted.
 */
interface PresenterOutput {
    val isReady: Boolean

    /** Press and always release one chord. */
    suspend fun tapChord(chord: KeyChord): Boolean

    /** Queue one relative motion step (already within -127..127). */
    fun queueMotion(dx: Int, dy: Int)

    /** Drop motion that was queued but not yet sent. */
    fun discardMotion()

    suspend fun tapMouseButton(buttonMask: Int): Boolean

    /** Send all-keys-up and no-buttons-pressed reports and clear local key state. */
    suspend fun releaseAll(): Boolean
}

enum class MotionSourceKind { GAME_ROTATION_VECTOR, ROTATION_VECTOR, GYROSCOPE, NONE }

/** Receives orientation change between two consecutive sensor samples. */
fun interface AngularDeltaSink {
    fun onAngularDelta(yawRad: Double, pitchRad: Double, dtSec: Double)
}

/**
 * Motion input port. start() always starts from a fresh reference orientation:
 * the first sample after start() only sets the baseline and produces no delta.
 */
interface MotionSource {
    val kind: MotionSourceKind

    /** Which phone axis the virtual beam leaves from; applied on the next start(). */
    var beamAxis: io.github.gaebobman.slidegyro.domain.motion.BeamAxis

    /** @return false if no usable sensor exists. Calling start() while running restarts it. */
    fun start(sink: AngularDeltaSink): Boolean

    /** Idempotent and safe to call from any thread. */
    fun stop()
}
