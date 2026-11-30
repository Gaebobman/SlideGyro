package io.github.gaebobman.slidegyro.infrastructure

import io.github.gaebobman.slidegyro.bluetooth.HidServiceController
import io.github.gaebobman.slidegyro.bluetooth.isConnected
import io.github.gaebobman.slidegyro.domain.session.PresentationSessionController
import io.github.gaebobman.slidegyro.infrastructure.hid.HidPresenterOutput
import io.github.gaebobman.slidegyro.infrastructure.persistence.PresenterSettingsRepository
import io.github.gaebobman.slidegyro.infrastructure.sensor.AndroidMotionSource
import io.github.gaebobman.slidegyro.sensor.AirMouseController
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * App-scoped wiring: owns the [PresentationSessionController] and feeds it the
 * Bluetooth connection state and persisted settings. Survives tab switches so laser
 * and connection state don't reset when the UI recomposes.
 */
@Singleton
class PresenterSession @Inject constructor(
    hidController: HidServiceController,
    output: HidPresenterOutput,
    private val motionSource: AndroidMotionSource,
    settingsRepository: PresenterSettingsRepository,
    airMouseController: AirMouseController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val controller = PresentationSessionController(scope, output, motionSource)

    init {
        scope.launch {
            hidController.connectionState
                .map { it.isConnected }
                .distinctUntilChanged()
                .collect { controller.onConnectionChanged(it) }
        }
        scope.launch {
            settingsRepository.settings.collect { s ->
                motionSource.beamAxis = s.beamAxis
                controller.setProfile(s.profile)
                controller.updateMotionSettings(s.motionSettings())
                controller.setReportRateHz(s.reportRateHz)
            }
        }
        scope.launch {
            controller.state
                .map { it.presentation.isTracking || it.presentation.isLaser }
                .distinctUntilChanged()
                .collect { airMouseController.suppressed = it }
        }
    }
}
