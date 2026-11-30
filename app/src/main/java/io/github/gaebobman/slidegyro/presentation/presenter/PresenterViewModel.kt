package io.github.gaebobman.slidegyro.presentation.presenter

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.gaebobman.slidegyro.bluetooth.ConnectionState
import io.github.gaebobman.slidegyro.bluetooth.HidServiceController
import io.github.gaebobman.slidegyro.domain.model.PresentationCommand
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile
import io.github.gaebobman.slidegyro.domain.motion.CalibrationResult
import io.github.gaebobman.slidegyro.domain.session.HostLaserState
import io.github.gaebobman.slidegyro.domain.session.SessionState
import io.github.gaebobman.slidegyro.infrastructure.PresenterSession
import io.github.gaebobman.slidegyro.infrastructure.persistence.PresenterSettings
import io.github.gaebobman.slidegyro.infrastructure.persistence.PresenterSettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CalibrationUi {
    data object Idle : CalibrationUi
    data object Running : CalibrationUi
    data class Done(val result: CalibrationResult) : CalibrationUi
}

@HiltViewModel
class PresenterViewModel @Inject constructor(
    private val session: PresenterSession,
    hidController: HidServiceController,
    private val settingsRepository: PresenterSettingsRepository,
    private val keyRouter: io.github.gaebobman.slidegyro.infrastructure.PresenterKeyRouter
) : ViewModel() {

    private val controller get() = session.controller

    val state: StateFlow<SessionState> = controller.state
    val connection: StateFlow<ConnectionState> = hidController.connectionState
    val settings: StateFlow<PresenterSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, PresenterSettings.DEFAULT)

    private val _calibration = MutableStateFlow<CalibrationUi>(CalibrationUi.Idle)
    val calibration: StateFlow<CalibrationUi> = _calibration.asStateFlow()

    fun laserDown() = controller.laserDown()
    fun laserUp() = controller.laserUp()
    fun laserCancel() = controller.laserCancel()
    fun next() = controller.send(PresentationCommand.NEXT_SLIDE)
    fun previous() = controller.send(PresentationCommand.PREVIOUS_SLIDE)
    fun blackScreen() = controller.send(PresentationCommand.BLACK_SCREEN)
    fun exitPresentation() = controller.send(PresentationCommand.EXIT_PRESENTATION)
    fun setMouseMode(on: Boolean) = controller.setMouseMode(on)
    fun leftClick() = controller.leftClick()
    fun onTouchDelta(dx: Float, dy: Float) = controller.onTouchDelta(dx, dy)
    fun toggleHostLaser() = controller.toggleHostLaserManually()
    fun confirmHostLaser(state: HostLaserState) = controller.confirmHostLaser(state)
    fun onHostPause() = controller.onHostPause()
    fun setVisible(v: Boolean) = keyRouter.setPresenterVisible(v)

    fun calibrate() {
        if (_calibration.value == CalibrationUi.Running) return
        _calibration.value = CalibrationUi.Running
        viewModelScope.launch { _calibration.value = CalibrationUi.Done(controller.calibrate(1000L)) }
    }

    fun dismissCalibration() { _calibration.value = CalibrationUi.Idle }

    fun setProfile(p: PresentationProfile) = save { settingsRepository.setProfile(p) }
    fun setSensitivity(v: Int) = save { settingsRepository.setSensitivity(v) }
    fun setSmoothing(v: Int) = save { settingsRepository.setSmoothing(v) }
    fun setDeadZone(v: Int) = save { settingsRepository.setDeadZone(v) }
    fun setAcceleration(v: Int) = save { settingsRepository.setAcceleration(v) }
    fun setInvertX(v: Boolean) = save { settingsRepository.setInvertX(v) }
    fun setInvertY(v: Boolean) = save { settingsRepository.setInvertY(v) }
    fun setReportRate(v: Int) = save { settingsRepository.setReportRate(v) }
    fun setHaptics(v: Boolean) = save { settingsRepository.setHaptics(v) }
    fun setKeepScreenAwake(v: Boolean) = save { settingsRepository.setKeepScreenAwake(v) }
    fun setPortraitLock(v: Boolean) = save { settingsRepository.setPortraitLock(v) }
    fun setVolumeKeys(v: Boolean) = save { settingsRepository.setVolumeKeys(v) }
    fun setBeamAxis(v: io.github.gaebobman.slidegyro.domain.motion.BeamAxis) = save { settingsRepository.setBeamAxis(v) }
    fun setPointerMapping(v: io.github.gaebobman.slidegyro.domain.motion.PointerMapping) = save { settingsRepository.setPointerMapping(v) }

    private fun save(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
