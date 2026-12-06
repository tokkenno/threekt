package com.aitorgf.threekt.loaders.textures

import com.aitorgf.threekt.math.color.ColorSpace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HDRLoaderTest {
    @Test
    fun decodesLinearRawPixelsInBottomUpOrder() {
        val header = "#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 2 +X 1\n".encodeToByteArray()
        val texture = HDRLoader().parse(header + byteArrayOf(-1, 0, 0, -127, 0, -1, 0, -128))
        assertEquals(1, texture.width)
        assertEquals(2, texture.height)
        assertEquals(ColorSpace.LinearSRGB, texture.colorSpace)
        assertEquals(listOf(0f, 1f, 0f, 1f, 2f, 0f, 0f, 1f), texture.data.toList())
    }

    @Test
    fun expandsChannelRunsAndRejectsTruncation() {
        val header = "#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y 1 +X 8\n".encodeToByteArray()
        val scanline = byteArrayOf(2, 2, 0, 8, -120, -1, -120, 0, -120, 0, -120, -128)
        val texture = HDRLoader().parse(header + scanline)
        assertEquals(List(8) { listOf(1f, 0f, 0f, 1f) }.flatten(), texture.data.toList())
        assertFailsWith<IllegalArgumentException> { HDRLoader().parse(header + scanline.copyOf(scanline.size - 1)) }
    }
}
