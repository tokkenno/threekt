package com.aitorgf.threekt.materials

import com.aitorgf.threekt.serializers.SerializedNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MaterialTest {
    @Test
    fun materialsDefaultToOpaqueFrontFacesWithDepth() {
        val material = MeshBasicMaterial()
        assertEquals(Side.Front, material.side)
        assertEquals(false, material.transparent)
        assertEquals(1.0, material.opacity)
        assertTrue(material.depthTest && material.depthWrite)
    }

    @Test
    fun colorWriteStencilAndPolygonOffsetDefaultsMatchThreeJs() {
        val material = MeshBasicMaterial()
        assertTrue(material.colorWrite)
        assertFalse(material.stencilWrite)
        assertEquals(0xff, material.stencilWriteMask)
        assertEquals(StencilFunc.Always, material.stencilFunc)
        assertEquals(0, material.stencilRef)
        assertEquals(0xff, material.stencilFuncMask)
        assertEquals(StencilOp.Keep, material.stencilFail)
        assertEquals(StencilOp.Keep, material.stencilZFail)
        assertEquals(StencilOp.Keep, material.stencilZPass)
        assertFalse(material.polygonOffset)
        assertEquals(0.0, material.polygonOffsetFactor)
        assertEquals(0.0, material.polygonOffsetUnits)
    }

    @Test
    fun colorWriteStencilAndPolygonOffsetSurviveSerialization() {
        val material = MeshBasicMaterial().apply {
            colorWrite = false
            stencilWrite = true
            stencilWriteMask = 0x0f
            stencilFunc = StencilFunc.NotEqual
            stencilRef = 3
            stencilFuncMask = 0x7f
            stencilFail = StencilOp.DecrementWrap
            stencilZFail = StencilOp.IncrementWrap
            stencilZPass = StencilOp.Replace
            polygonOffset = true
            polygonOffsetFactor = -1.5
            polygonOffsetUnits = -4.0
        }
        for (node in listOf(material.serialize(), SerializedNode.fromBinary(material.serialize().binary()))) {
            val restored = MeshBasicMaterial().apply { deserialize(node) }
            assertFalse(restored.colorWrite)
            assertTrue(restored.stencilWrite)
            assertEquals(0x0f, restored.stencilWriteMask)
            assertEquals(StencilFunc.NotEqual, restored.stencilFunc)
            assertEquals(3, restored.stencilRef)
            assertEquals(0x7f, restored.stencilFuncMask)
            assertEquals(StencilOp.DecrementWrap, restored.stencilFail)
            assertEquals(StencilOp.IncrementWrap, restored.stencilZFail)
            assertEquals(StencilOp.Replace, restored.stencilZPass)
            assertTrue(restored.polygonOffset)
            assertEquals(-1.5, restored.polygonOffsetFactor)
            assertEquals(-4.0, restored.polygonOffsetUnits)
        }
    }
}
