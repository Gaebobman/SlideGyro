package io.github.gaebobman.slidegyro.domain.model

/** HID Keyboard/Keypad page (0x07) usages used by the presenter. Values per HID Usage Tables 1.x. */
object HidUsage {
    const val A = 0x04
    const val B = 0x05
    const val L = 0x0F
    const val ESCAPE = 0x29
    const val PAGE_UP = 0x4B
    const val PAGE_DOWN = 0x4E
    const val RIGHT_ARROW = 0x4F
    const val LEFT_ARROW = 0x50
}

/** Boot keyboard modifier byte bits (bit order = usages 0xE0..0xE7 in the descriptor). */
object HidModifier {
    const val NONE = 0x00
    const val LEFT_CTRL = 0x01
    const val LEFT_SHIFT = 0x02
    const val LEFT_ALT = 0x04
    const val LEFT_GUI = 0x08
}

/** One key press with optional modifiers. Sent as a single press/release pair. */
data class KeyChord(val usage: Int, val modifiers: Int = HidModifier.NONE)

/** How the host application's native laser is switched. */
enum class LaserCommandStyle {
    /** Separate ON and OFF shortcuts (PowerPoint: Ctrl/Cmd+L on, Ctrl/Cmd+A off). */
    EXPLICIT,
    /** One shortcut flips the state (Google Slides: L). Host state can't be read back. */
    TOGGLE
}

enum class PresentationProfile(
    val storageKey: String,
    val label: String,
    val laserStyle: LaserCommandStyle
) {
    POWERPOINT_WINDOWS("ppt_win", "PowerPoint · Windows", LaserCommandStyle.EXPLICIT),
    POWERPOINT_MACOS("ppt_mac", "PowerPoint · macOS", LaserCommandStyle.EXPLICIT),
    GOOGLE_SLIDES("gslides", "Google Slides", LaserCommandStyle.TOGGLE);

    companion object {
        val DEFAULT = POWERPOINT_WINDOWS
        fun fromStorageKey(key: String?): PresentationProfile =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

enum class PresentationCommand {
    NEXT_SLIDE,
    PREVIOUS_SLIDE,
    BLACK_SCREEN,
    EXIT_PRESENTATION,
    LASER_ACTIVATE,
    LASER_DEACTIVATE
}

/**
 * Profile → shortcut table (see docs/hid-protocol.md). Shortcuts assume the deck is in
 * Slide Show / Present mode and the slideshow window has keyboard focus.
 */
object ShortcutMapper {
    fun chordFor(profile: PresentationProfile, command: PresentationCommand): KeyChord = when (command) {
        PresentationCommand.NEXT_SLIDE -> KeyChord(HidUsage.RIGHT_ARROW)
        PresentationCommand.PREVIOUS_SLIDE -> KeyChord(HidUsage.LEFT_ARROW)
        PresentationCommand.BLACK_SCREEN -> KeyChord(HidUsage.B)
        PresentationCommand.EXIT_PRESENTATION -> KeyChord(HidUsage.ESCAPE)
        PresentationCommand.LASER_ACTIVATE -> when (profile) {
            PresentationProfile.POWERPOINT_WINDOWS -> KeyChord(HidUsage.L, HidModifier.LEFT_CTRL)
            PresentationProfile.POWERPOINT_MACOS -> KeyChord(HidUsage.L, HidModifier.LEFT_GUI)
            PresentationProfile.GOOGLE_SLIDES -> KeyChord(HidUsage.L)
        }
        PresentationCommand.LASER_DEACTIVATE -> when (profile) {
            PresentationProfile.POWERPOINT_WINDOWS -> KeyChord(HidUsage.A, HidModifier.LEFT_CTRL)
            PresentationProfile.POWERPOINT_MACOS -> KeyChord(HidUsage.A, HidModifier.LEFT_GUI)
            PresentationProfile.GOOGLE_SLIDES -> KeyChord(HidUsage.L)
        }
    }
}
