package io.github.gaebobman.slidegyro.infrastructure.persistence

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile
import io.github.gaebobman.slidegyro.domain.motion.MotionSettings
import io.github.gaebobman.slidegyro.domain.motion.PointerMapping
import io.github.gaebobman.slidegyro.domain.motion.BeamAxis
import io.github.gaebobman.slidegyro.domain.session.PresentationSessionController
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.presenterDataStore by preferencesDataStore(name = "slidegyro_presenter")

data class PresenterSettings(
    val profile: PresentationProfile = PresentationProfile.DEFAULT,
    val sensitivity: Int = 10,          // 1..20
    val smoothingPercent: Int = 40,     // 0..90
    val deadZoneTenthsDeg: Int = 10,    // 0..50 -> 0.0..5.0 deg/s
    val accelerationPercent: Int = 30,  // 0..100
    val invertX: Boolean = false,
    val invertY: Boolean = false,
    val reportRateHz: Int = PresentationSessionController.DEFAULT_REPORT_RATE_HZ,
    val haptics: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val portraitLock: Boolean = true,
    val volumeKeys: Boolean = true,
    val pointerMapping: PointerMapping = PointerMapping.DIRECT,
    val beamAxis: BeamAxis = BeamAxis.TOP_EDGE
) {
    fun motionSettings() = MotionSettings.fromUserLevels(
        sensitivity, smoothingPercent, deadZoneTenthsDeg, accelerationPercent, invertX, invertY, pointerMapping
    )

    companion object {
        val DEFAULT = PresenterSettings()
        val REPORT_RATES = listOf(30, 60, 90, 120)
    }
}

/** Local-only persistence (Jetpack DataStore). Nothing leaves the device. */
@Singleton
class PresenterSettingsRepository @Inject constructor(
    @ApplicationContext context: Context
) {
    private val store = context.presenterDataStore

    private object Keys {
        val PROFILE = stringPreferencesKey("profile")
        val SENSITIVITY = intPreferencesKey("sensitivity")
        val SMOOTHING = intPreferencesKey("smoothing_percent")
        val DEAD_ZONE = intPreferencesKey("dead_zone_tenths_deg")
        val ACCELERATION = intPreferencesKey("acceleration_percent")
        val INVERT_X = booleanPreferencesKey("invert_x")
        val INVERT_Y = booleanPreferencesKey("invert_y")
        val REPORT_RATE = intPreferencesKey("report_rate_hz")
        val HAPTICS = booleanPreferencesKey("haptics")
        val KEEP_AWAKE = booleanPreferencesKey("keep_screen_awake")
        val PORTRAIT = booleanPreferencesKey("portrait_lock")
        val VOLUME_KEYS = booleanPreferencesKey("volume_keys")
        val POINTER_MAPPING = stringPreferencesKey("pointer_mapping")
        val BEAM_AXIS = stringPreferencesKey("beam_axis")
    }

    val settings: Flow<PresenterSettings> = store.data.map { it.toSettings() }

    private fun Preferences.toSettings(): PresenterSettings {
        val d = PresenterSettings.DEFAULT
        return PresenterSettings(
            profile = PresentationProfile.fromStorageKey(this[Keys.PROFILE]),
            sensitivity = this[Keys.SENSITIVITY] ?: d.sensitivity,
            smoothingPercent = this[Keys.SMOOTHING] ?: d.smoothingPercent,
            deadZoneTenthsDeg = this[Keys.DEAD_ZONE] ?: d.deadZoneTenthsDeg,
            accelerationPercent = this[Keys.ACCELERATION] ?: d.accelerationPercent,
            invertX = this[Keys.INVERT_X] ?: d.invertX,
            invertY = this[Keys.INVERT_Y] ?: d.invertY,
            reportRateHz = this[Keys.REPORT_RATE] ?: d.reportRateHz,
            haptics = this[Keys.HAPTICS] ?: d.haptics,
            keepScreenAwake = this[Keys.KEEP_AWAKE] ?: d.keepScreenAwake,
            portraitLock = this[Keys.PORTRAIT] ?: d.portraitLock,
            volumeKeys = this[Keys.VOLUME_KEYS] ?: d.volumeKeys,
            pointerMapping = this[Keys.POINTER_MAPPING]
                ?.let { k -> PointerMapping.entries.firstOrNull { it.name == k } } ?: d.pointerMapping,
            beamAxis = this[Keys.BEAM_AXIS]
                ?.let { k -> BeamAxis.entries.firstOrNull { it.name == k } } ?: d.beamAxis
        )
    }

    suspend fun setProfile(v: PresentationProfile) = store.edit { it[Keys.PROFILE] = v.storageKey }
    suspend fun setSensitivity(v: Int) = store.edit { it[Keys.SENSITIVITY] = v.coerceIn(1, 20) }
    suspend fun setSmoothing(v: Int) = store.edit { it[Keys.SMOOTHING] = v.coerceIn(0, 90) }
    suspend fun setDeadZone(v: Int) = store.edit { it[Keys.DEAD_ZONE] = v.coerceIn(0, 50) }
    suspend fun setAcceleration(v: Int) = store.edit { it[Keys.ACCELERATION] = v.coerceIn(0, 100) }
    suspend fun setInvertX(v: Boolean) = store.edit { it[Keys.INVERT_X] = v }
    suspend fun setInvertY(v: Boolean) = store.edit { it[Keys.INVERT_Y] = v }
    suspend fun setReportRate(v: Int) = store.edit { it[Keys.REPORT_RATE] = v }
    suspend fun setHaptics(v: Boolean) = store.edit { it[Keys.HAPTICS] = v }
    suspend fun setKeepScreenAwake(v: Boolean) = store.edit { it[Keys.KEEP_AWAKE] = v }
    suspend fun setPortraitLock(v: Boolean) = store.edit { it[Keys.PORTRAIT] = v }
    suspend fun setVolumeKeys(v: Boolean) = store.edit { it[Keys.VOLUME_KEYS] = v }
    suspend fun setPointerMapping(v: PointerMapping) = store.edit { it[Keys.POINTER_MAPPING] = v.name }
    suspend fun setBeamAxis(v: BeamAxis) = store.edit { it[Keys.BEAM_AXIS] = v.name }
}
