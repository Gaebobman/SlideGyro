package io.github.gaebobman.slidegyro.infrastructure.hid

/**
 * Pure (Android-free) encoder for the report payloads defined in
 * [io.github.gaebobman.slidegyro.bluetooth.HidDescriptors.COMBINED_DESCRIPTOR].
 *
 * The payload passed to BluetoothHidDevice.sendReport() excludes the Report ID byte
 * (the ID is passed separately), so the lengths below are the descriptor's per-ID
 * input report sizes in bytes. HidDescriptorLayoutTest parses the descriptor and
 * asserts these constants match it.
 */
object HidReportEncoder {
    const val KEYBOARD_REPORT_LENGTH = 8   // modifier, reserved, 6 key slots
    const val MOUSE_REPORT_LENGTH = 5      // buttons(5 bits + 3 pad), X, Y, wheel, AC pan
    const val CONSUMER_REPORT_LENGTH = 2   // 12-bit usage + 4-bit pad

    const val REL_MIN = -127
    const val REL_MAX = 127
    const val MAX_KEY_SLOTS = 6

    fun keyboard(modifiers: Int, keys: IntArray): ByteArray {
        require(keys.size <= MAX_KEY_SLOTS) { "at most $MAX_KEY_SLOTS keys per boot keyboard report" }
        val payload = ByteArray(KEYBOARD_REPORT_LENGTH)
        payload[0] = (modifiers and 0xFF).toByte()
        payload[1] = 0x00
        for (i in keys.indices) payload[2 + i] = (keys[i] and 0xFF).toByte()
        return payload
    }

    fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int = 0, hWheel: Int = 0): ByteArray {
        val payload = ByteArray(MOUSE_REPORT_LENGTH)
        payload[0] = (buttons and 0x1F).toByte()
        payload[1] = dx.coerceIn(REL_MIN, REL_MAX).toByte()
        payload[2] = dy.coerceIn(REL_MIN, REL_MAX).toByte()
        payload[3] = wheel.coerceIn(REL_MIN, REL_MAX).toByte()
        payload[4] = hWheel.coerceIn(REL_MIN, REL_MAX).toByte()
        return payload
    }

    fun consumer(usage: Int): ByteArray = byteArrayOf(
        (usage and 0xFF).toByte(),
        ((usage shr 8) and 0x0F).toByte()
    )
}
