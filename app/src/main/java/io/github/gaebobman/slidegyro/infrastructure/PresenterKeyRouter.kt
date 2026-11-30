package io.github.gaebobman.slidegyro.infrastructure

import android.view.KeyEvent
import io.github.gaebobman.slidegyro.domain.model.PresentationCommand
import io.github.gaebobman.slidegyro.infrastructure.persistence.PresenterSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Physical-button presenter controls (hardware test 2026-11-30: holding a phone like a
 * laser pointer while reaching an on-screen button was awkward).
 *
 *   Volume Down held -> laser on while held
 *   Volume Up        -> next slide (auto-repeat ignored)
 *
 * Active only while the Presenter screen is visible and a host is connected; otherwise
 * the keys fall through to Linkpad's volume handling / the system.
 */
@Singleton
class PresenterKeyRouter @Inject constructor(
    private val session: PresenterSession,
    settingsRepository: PresenterSettingsRepository
) {
    @Volatile private var visible = false
    @Volatile private var enabled = true
    private var laserKeyHeld = false

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            settingsRepository.settings.collect { enabled = it.volumeKeys }
        }
    }

    private val active: Boolean
        get() = visible && enabled && session.controller.state.value.connected

    fun setPresenterVisible(v: Boolean) {
        visible = v
        if (!v && laserKeyHeld) {
            laserKeyHeld = false
            session.controller.laserCancel()
        }
    }

    /** @return true if the event was consumed. Call from Activity.onKeyDown. */
    fun onKeyDown(keyCode: Int, repeatCount: Int): Boolean {
        if (!active) return false
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (repeatCount == 0 && !laserKeyHeld) {
                    laserKeyHeld = true
                    session.controller.laserDown()
                }
                true
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (repeatCount == 0) session.controller.send(PresentationCommand.NEXT_SLIDE)
                true
            }
            else -> false
        }
    }

    /** @return true if the event was consumed. Call from Activity.onKeyUp. */
    fun onKeyUp(keyCode: Int): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && laserKeyHeld) {
            laserKeyHeld = false
            session.controller.laserUp()
            return true
        }
        return active && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
    }
}
