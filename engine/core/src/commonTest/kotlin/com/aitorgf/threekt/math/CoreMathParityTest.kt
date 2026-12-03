package com.aitorgf.threekt.math

import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.math.CoordinateSystem
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.math.color.CssColorNames
import com.aitorgf.threekt.math.color.HSL
import com.aitorgf.threekt.math.color.RGB
import com.aitorgf.threekt.objects.Mesh
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreMathParityTest {
    @Test
    fun arrayFrustumUsesActiveCameraProjectionsAndMeshWorldBounds() {
        val left = PerspectiveCamera(fov = 60.0, near = 1.0, far = 10.0)
        val right = PerspectiveCamera(fov = 60.0, near = 1.0, far = 10.0)
        right.coordinateSystem = CoordinateSystem.WebGPU
        right.reversedDepth = true
        right.updateProjectionMatrix()
        right.position.x = 10.0
        right.updateMatrixWorld()
        val mesh = Mesh(BoxGeometry())
        mesh.position.set(10.0, 0.0, -5.0)
        mesh.updateMatrixWorld()

        val frustums = FrustumArray().setFromArrayCamera(listOf(left, right))
        assertTrue(frustums.intersectsObject(mesh))
        assertTrue(frustums.copy().intersectsObject(mesh))
        assertComponents(doubleArrayOf(9.5, -0.5, -5.5), CoreBox3.setFromObject(Box3(), mesh, true).min.toArray())
        frustums.setFromArrayCamera(listOf(left))
        assertFalse(frustums.intersectsObject(mesh))
    }

    @Test
    fun cssColorAndSphericalIrradianceMatchThreeJs() {
        val color = Color("hsl(215, 75%, 55%)")
        assertComponents(doubleArrayOf(0.03713395305732496, 0.2083017778510861, 0.7629030623387469), color.toArray())
        assertEquals(0x663399, Color("rebeccapurple").getHex())
        assertEquals(0xff8800, Color("#f80").getHex())
        assertEquals("color(srgb-linear 0.250 0.500 0.750)", Color(0.25, 0.5, 0.75).getStyle(ColorSpace.LinearSRGB))
        val sh = SphericalHarmonics3().fromArray(DoubleArray(27) { it / 16.0 })
        val irradiance = sh.getIrradianceAt(Vector3(2.0, 3.0, 6.0).normalize(), Vector3())
        assertComponents(doubleArrayOf(1.4956276989795918, 1.7068293163265305, 1.9180309336734693), irradiance.toArray())
    }

    @Test
    fun namedAndComponentColorsConvertToWorkingColors() {
        assertEquals(0x663399, CssColorNames.REBECCA_PURPLE.toColor().getHex())
        assertEquals(0xff0000, HSL(h = 0.0, s = 1.0, l = 0.5).toColor().getHex())
        assertEquals(Color(0.5, 0.25, 0.0), RGB(0.5, 0.25, 0.0).toColor())
        assertEquals(0x804000, RGB(0.5, 0.25, 0.0).toColor(ColorSpace.SRGB).getHex())
    }

    private fun assertComponents(expected: DoubleArray, actual: DoubleArray) {
        assertEquals(expected.size, actual.size)
        for (index in expected.indices) assertEquals(expected[index], actual[index], 1e-12, "component $index")
    }
}
