package io.github.gaebobman.slidegyro.infrastructure.hid

import io.github.gaebobman.slidegyro.bluetooth.HidReportSender
import io.github.gaebobman.slidegyro.domain.model.KeyChord
import io.github.gaebobman.slidegyro.domain.session.PresenterOutput
import javax.inject.Inject
import javax.inject.Singleton

/** Adapts Linkpad's [HidReportSender] (BluetoothHidDevice) to the domain output port. */
@Singleton
class HidPresenterOutput @Inject constructor(
    private val sender: HidReportSender
) : PresenterOutput {

    override val isReady: Boolean get() = sender.isReady()

    override suspend fun tapChord(chord: KeyChord): Boolean =
        sender.tapChord(chord.usage, chord.modifiers, KEY_HOLD_MS)

    override fun queueMotion(dx: Int, dy: Int) = sender.queueMouseMove(dx, dy)

    override fun discardMotion() = sender.discardPendingMotion()

    override suspend fun tapMouseButton(buttonMask: Int): Boolean {
        if (!sender.isReady()) return false
        sender.tapMouseClick(buttonMask)
        return sender.isReady()
    }

    override suspend fun releaseAll(): Boolean = sender.releaseAll()

    private companion object {
        /**
         * Long enough for hosts to register the key, far below the ~500 ms OS
         * auto-repeat delay, so one tap is always exactly one slide.
         */
        const val KEY_HOLD_MS = 20L
    }
}
