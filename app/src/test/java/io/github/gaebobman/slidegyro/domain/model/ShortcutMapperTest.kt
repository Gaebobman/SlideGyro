package io.github.gaebobman.slidegyro.domain.model

import io.github.gaebobman.slidegyro.domain.model.PresentationCommand.*
import io.github.gaebobman.slidegyro.domain.model.PresentationProfile.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ShortcutMapperTest {

    private fun chord(p: PresentationProfile, c: PresentationCommand) = ShortcutMapper.chordFor(p, c)

    @Test
    fun navigationIsArrowKeysWithoutModifiersOnAllProfiles() {
        for (p in PresentationProfile.entries) {
            assertEquals(KeyChord(0x4F, 0), chord(p, NEXT_SLIDE))
            assertEquals(KeyChord(0x50, 0), chord(p, PREVIOUS_SLIDE))
            assertEquals(KeyChord(0x05, 0), chord(p, BLACK_SCREEN))
            assertEquals(KeyChord(0x29, 0), chord(p, EXIT_PRESENTATION))
        }
    }

    @Test
    fun powerPointWindowsUsesCtrl() {
        assertEquals(KeyChord(HidUsage.L, HidModifier.LEFT_CTRL), chord(POWERPOINT_WINDOWS, LASER_ACTIVATE))
        assertEquals(KeyChord(HidUsage.A, HidModifier.LEFT_CTRL), chord(POWERPOINT_WINDOWS, LASER_DEACTIVATE))
    }

    @Test
    fun powerPointMacUsesCommandNotCtrl() {
        assertEquals(KeyChord(HidUsage.L, HidModifier.LEFT_GUI), chord(POWERPOINT_MACOS, LASER_ACTIVATE))
        assertEquals(KeyChord(HidUsage.A, HidModifier.LEFT_GUI), chord(POWERPOINT_MACOS, LASER_DEACTIVATE))
    }

    @Test
    fun googleSlidesLaserIsPlainLToggle() {
        assertEquals(KeyChord(HidUsage.L), chord(GOOGLE_SLIDES, LASER_ACTIVATE))
        assertEquals(KeyChord(HidUsage.L), chord(GOOGLE_SLIDES, LASER_DEACTIVATE))
        assertEquals(LaserCommandStyle.TOGGLE, GOOGLE_SLIDES.laserStyle)
        assertEquals(LaserCommandStyle.EXPLICIT, POWERPOINT_WINDOWS.laserStyle)
        assertEquals(LaserCommandStyle.EXPLICIT, POWERPOINT_MACOS.laserStyle)
    }

    @Test
    fun profileStorageRoundTripAndFallback() {
        for (p in PresentationProfile.entries) assertEquals(p, PresentationProfile.fromStorageKey(p.storageKey))
        assertEquals(PresentationProfile.DEFAULT, PresentationProfile.fromStorageKey("garbage"))
        assertEquals(PresentationProfile.DEFAULT, PresentationProfile.fromStorageKey(null))
    }
}
