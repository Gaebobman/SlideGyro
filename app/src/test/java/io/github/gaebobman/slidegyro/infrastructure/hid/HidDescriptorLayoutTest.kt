package io.github.gaebobman.slidegyro.infrastructure.hid

import io.github.gaebobman.slidegyro.bluetooth.HidDescriptors
import io.github.gaebobman.slidegyro.bluetooth.HidKeyCode
import io.github.gaebobman.slidegyro.bluetooth.MODIFIER_LEFT_ALT
import io.github.gaebobman.slidegyro.bluetooth.MODIFIER_LEFT_CTRL
import io.github.gaebobman.slidegyro.bluetooth.MODIFIER_LEFT_GUI
import io.github.gaebobman.slidegyro.bluetooth.MODIFIER_LEFT_SHIFT
import io.github.gaebobman.slidegyro.domain.model.HidModifier
import io.github.gaebobman.slidegyro.domain.model.HidUsage
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Parses COMBINED_DESCRIPTOR (HID 1.11 short items) and checks that the encoder's report
 * lengths and the domain usage/modifier constants agree with the actual descriptor.
 */
class HidDescriptorLayoutTest {

    private data class Layout(val inputBits: Map<Int, Int>, val logicalRanges: List<Pair<Int, Int>>)

    private fun parse(d: ByteArray): Layout {
        val bits = LinkedHashMap<Int, Int>()
        val ranges = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var reportId = 0
        var size = 0
        var count = 0
        var logMin = 0
        var logMax = 0
        while (i < d.size) {
            val prefix = d[i].toInt() and 0xFF
            val len = when (prefix and 0x03) { 3 -> 4; else -> prefix and 0x03 }
            val type = (prefix shr 2) and 0x03
            val tag = (prefix shr 4) and 0x0F
            var unsigned = 0L
            for (k in 0 until len) unsigned = unsigned or ((d[i + 1 + k].toLong() and 0xFF) shl (8 * k))
            val signed = when (len) {
                1 -> d[i + 1].toInt()
                2 -> ((d[i + 1].toInt() and 0xFF) or (d[i + 2].toInt() shl 8)).toShort().toInt()
                4 -> unsigned.toInt()
                else -> 0
            }
            when (type) {
                0 -> if (tag == 0x8) { // Input
                    bits[reportId] = (bits[reportId] ?: 0) + size * count
                    ranges += logMin to logMax
                }
                1 -> when (tag) {      // Global
                    0x1 -> logMin = signed
                    0x2 -> logMax = if (logMin >= 0) unsigned.toInt() else signed
                    0x7 -> size = unsigned.toInt()
                    0x8 -> reportId = unsigned.toInt()
                    0x9 -> count = unsigned.toInt()
                }
            }
            i += 1 + len
        }
        return Layout(bits, ranges)
    }

    private val layout = parse(HidDescriptors.COMBINED_DESCRIPTOR)

    @Test
    fun keyboardReportLengthMatchesDescriptor() {
        assertEquals(HidReportEncoder.KEYBOARD_REPORT_LENGTH * 8, layout.inputBits[HidDescriptors.REPORT_ID_KEYBOARD.toInt()])
    }

    @Test
    fun mouseReportLengthMatchesDescriptor() {
        assertEquals(HidReportEncoder.MOUSE_REPORT_LENGTH * 8, layout.inputBits[HidDescriptors.REPORT_ID_MOUSE.toInt()])
    }

    @Test
    fun consumerReportLengthMatchesDescriptor() {
        assertEquals(HidReportEncoder.CONSUMER_REPORT_LENGTH * 8, layout.inputBits[HidDescriptors.REPORT_ID_CONSUMER.toInt()])
    }

    @Test
    fun relativeAxesUseMinus127To127() {
        // Mouse X/Y/Wheel and AC Pan inputs are declared -127..127.
        assertEquals(2, layout.logicalRanges.count { it == (-127 to 127) })
        assertEquals(-127, HidReportEncoder.REL_MIN)
        assertEquals(127, HidReportEncoder.REL_MAX)
    }

    @Test
    fun domainUsagesMatchUpstreamKeyCodes() {
        assertEquals(HidKeyCode.A.code.toInt(), HidUsage.A)
        assertEquals(HidKeyCode.B.code.toInt(), HidUsage.B)
        assertEquals(HidKeyCode.L.code.toInt(), HidUsage.L)
        assertEquals(HidKeyCode.ESCAPE.code.toInt(), HidUsage.ESCAPE)
        assertEquals(HidKeyCode.PAGE_UP.code.toInt(), HidUsage.PAGE_UP)
        assertEquals(HidKeyCode.PAGE_DOWN.code.toInt(), HidUsage.PAGE_DOWN)
        assertEquals(HidKeyCode.RIGHT_ARROW.code.toInt(), HidUsage.RIGHT_ARROW)
        assertEquals(HidKeyCode.LEFT_ARROW.code.toInt(), HidUsage.LEFT_ARROW)
        assertEquals(0x4F, HidUsage.RIGHT_ARROW)
        assertEquals(0x50, HidUsage.LEFT_ARROW)
        assertEquals(0x0F, HidUsage.L)
    }

    @Test
    fun modifierBitsMatchDescriptorOrder() {
        // Descriptor: Usage Min 0xE0 (LeftCtrl) .. Usage Max 0xE7, 8 x 1 bit -> bit n = usage 0xE0+n
        assertEquals(MODIFIER_LEFT_CTRL, HidModifier.LEFT_CTRL)   // 0xE0 -> bit 0
        assertEquals(MODIFIER_LEFT_SHIFT, HidModifier.LEFT_SHIFT) // 0xE1 -> bit 1
        assertEquals(MODIFIER_LEFT_ALT, HidModifier.LEFT_ALT)     // 0xE2 -> bit 2
        assertEquals(MODIFIER_LEFT_GUI, HidModifier.LEFT_GUI)     // 0xE3 -> bit 3
        assertEquals(0x08, HidModifier.LEFT_GUI)
    }
}
