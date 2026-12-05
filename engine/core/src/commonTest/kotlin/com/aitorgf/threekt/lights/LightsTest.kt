package com.aitorgf.threekt.lights

import com.aitorgf.threekt.lights.webgpu.IESSpotLight
import com.aitorgf.threekt.lights.webgpu.ProjectorLight
import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.SerializableTypes
import com.aitorgf.threekt.textures.Uint8DataTexture
import kotlin.test.*

class LightsTest {
    @Test
    fun lightProbeCopiesAndRestoresItsCoefficients() {
        val probe = LightProbe(intensity = 0.75)
        probe.sh.coefficients[2].set(1.0, 2.0, 3.0)
        val clone = probe.clone()
        assertNotSame(probe.sh, clone.sh)
        assertEquals(probe.sh, clone.sh)

        val restored = assertIs<LightProbe>(SerializableTypes.restore<LightProbe>(probe.serialize(), null))
        assertEquals(probe.sh, restored.sh)
        assertEquals(0.75, restored.intensity)
    }

    @Test
    fun webGpuSpotlightsCopyAndRestoreTheirProperties() {
        val profile = Uint8DataTexture(byteArrayOf(1, 2, 3, 4), 1, 1)
        val ies = IESSpotLight().apply { iesMap = profile }
        assertSame(profile, ies.clone().iesMap)
        val restoredIes = assertIs<IESSpotLight>(SerializableTypes.restore<IESSpotLight>(ies.serialize(), null))
        assertEquals(profile.data.toList(), assertIs<Uint8DataTexture>(restoredIes.iesMap).data.toList())

        val projector = ProjectorLight().apply {
            aspect = 2.0
            map = profile
        }
        assertSame(profile, projector.clone().map)
        assertEquals(2.0, projector.clone().aspect)
        val restoredProjector = assertIs<ProjectorLight>(SerializableTypes.restore<ProjectorLight>(projector.serialize(), null))
        assertEquals(2.0, restoredProjector.aspect)
        assertEquals(profile.data.toList(), assertIs<Uint8DataTexture>(restoredProjector.map).data.toList())
    }

    @Test
    fun lightsAndPhongMaterialsUseThreeJsDefaults() {
        val directional = DirectionalLight()
        assertEquals(Vector3(0.0, 1.0, 0.0), directional.position)
        assertEquals(1.0, directional.intensity)
        assertEquals(Vector3(), directional.target.position)
        assertEquals(Color(0xcccccc), AmbientLight(0xcccccc).color)
        val material = MeshPhongMaterial()
        assertEquals(Color(0x111111), material.specular)
        assertEquals(30.0, material.shininess)
        assertEquals(Color(0.0, 0.0, 0.0), material.emissive)
        assertEquals(true, material.fog)
    }
}
