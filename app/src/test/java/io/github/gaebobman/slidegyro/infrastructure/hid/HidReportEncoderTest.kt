package io.github.gaebobman.slidegyro.infrastructure.hid

import io.github.gaebobman.slidegyro.domain.model.HidModifier
import io.github.gaebobman.slidegyro.domain.model.HidUsage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HidReportEncoderTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun ctrlLPress() {
        val r = HidReportEncoder.keyboard(HidModifier.LEFT_CTRL, intArrayOf(HidUsage.L, 0, 0, 0, 0, 0))
        assertArrayEquals(bytes(0x01, 0x00, 0x0F, 0, 0, 0, 0, 0), r)
    }

    @Test
    fun cmdAPress() {
        val r = HidReportEncoder.keyboard(HidModifier.LEFT_GUI, intArrayOf(HidUsage.A))
        assertArrayEquals(bytes(0x08, 0x00, 0x04, 0, 0, 0, 0, 0), r)
    }

    @Test
    fun releaseIsAllZero() {
        assertArrayEquals(ByteArray(8), HidReportEncoder.keyboard(0, IntArray(6)))
    }

    @Test
    fun mouseReportLayoutAndClamp() {
        val r = HidReportEncoder.mouse(buttons = 0x01, dx = 300, dy = -300, wheel = 5)
        assertEquals(5, r.size)
        assertArrayEquals(bytes(0x01, 127, -127, 5, 0), r)
    }

    @Test
    fun mouseButtonsMaskedToFiveBits() {
        assertEquals(0x1F, HidReportEncoder.mouse(0xFF, 0, 0)[0].toInt())
    }

    @Test
    fun negativeDeltaIsTwosComplement() {
        assertEquals(0xFF, HidReportEncoder.mouse(0, -1, 0)[1].toInt() and 0xFF)
    }

    @Test
    fun consumerUsageLittleEndian12Bit() {
        assertArrayEquals(bytes(0x23, 0x02), HidReportEncoder.consumer(0x223))
    }
}
