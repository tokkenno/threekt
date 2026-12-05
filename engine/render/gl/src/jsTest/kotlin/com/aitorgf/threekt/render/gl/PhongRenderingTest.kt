package com.aitorgf.threekt.render.gl

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.geometries.BoxGeometry
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.lights.webgpu.IESSpotLight
import com.aitorgf.threekt.lights.webgpu.ProjectorLight
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.SphericalHarmonics3
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.math.Vector4
import com.aitorgf.threekt.objects.ClippingGroup
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.objects.SkinnedMesh
import com.aitorgf.threekt.render.gl.materials.ShaderMaterial
import com.aitorgf.threekt.render.gl.webgl.ShadowMapType
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.CubeTexture
import com.aitorgf.threekt.textures.Uint8DataTexture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.*

class PhongRenderingTest {
    private fun withScene(block: (renderer: WebGLRenderer, gl: dynamic, scene: Scene, material: MeshPhongMaterial, camera: OrthographicCamera) -> Unit) {
        val canvas: dynamic = js("document.createElement('canvas')")
        canvas.width = 32
        canvas.height = 32
        val gl = assertNotNull(canvas.getContext("webgl2"), "A WebGL2 context is required.")
        val renderer = WebGLRenderer(WebGL2Context(canvas))
        try {
            // A triangle facing +Z that covers the view, with matching normals.
            val geometry = BufferGeometry()
                .setAttribute("position", Float32BufferAttribute(floatArrayOf(-1f, -1f, 0f, 3f, -1f, 0f, -1f, 3f, 0f), 3))
                .setAttribute("normal", Float32BufferAttribute(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f), 3))
            val material = MeshPhongMaterial().apply { specular.set(0.0, 0.0, 0.0) }
            val scene = Scene()
            scene.add(Mesh(geometry, material))
            block(renderer, gl, scene, material, OrthographicCamera().apply { position.z = 1.0 })
            assertEquals(gl.NO_ERROR, gl.getError())
        } finally {
            renderer.dispose()
        }
    }

    private fun read(gl: dynamic, x: Int = 16, y: Int = 16): List<Int> {
        val pixels: dynamic = js("new Uint8Array(4)")
        gl.readPixels(x, y, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixels)
        return List(4) { pixels[it].unsafeCast<Int>() }
    }

    private fun assertGray(expected: Int, actual: List<Int>, tolerance: Int = 2) {
        assertTrue((0..2).all { abs(actual[it] - expected) <= tolerance } && actual[3] == 255, "Expected gray $expected, got $actual")
    }

    @Test
    fun neutralToneMappingCompressesHighlightsBeforeDisplayEncoding() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        val material = MeshLambertMaterial(Color(3.0, 1.0, 0.25))
        mesh.material = material
        scene.add(AmbientLight(intensity = PI))

        renderer.render(scene, camera)
        val unclamped = listOf(255, 255, 137, 255)
        assertEquals(unclamped, read(gl))

        renderer.toneMapping = ToneMapping.Neutral
        renderer.render(scene, camera)
        assertEquals(listOf(252, 182, 144, 255), read(gl))
        val programCount = renderer.programCount

        renderer.toneMappingExposure = 0.5
        renderer.render(scene, camera)
        assertEquals(listOf(248, 158, 97, 255), read(gl))
        assertEquals(programCount, renderer.programCount)

        val target = WebGLRenderTarget(1, 1, RenderTargetType.Float)
        renderer.setRenderTarget(target)
        try {
            renderer.render(scene, camera)
            val color = FloatArray(4)
            renderer.readRenderTargetPixels(target, 0, 0, 1, 1, color)
            assertEquals(3.0f, color[0], 0.0001f)
            assertEquals(1.0f, color[1], 0.0001f)
            assertEquals(0.25f, color[2], 0.0001f)
        } finally {
            renderer.setRenderTarget(null)
            target.dispose()
        }

        material.toneMapped = false
        renderer.render(scene, camera)
        assertEquals(unclamped, read(gl))
    }

    @Test
    fun shaderMaterialCanApplyNeutralToneMappingThroughItsChunk() = withScene { renderer, gl, scene, _, camera ->
        (scene.children.first() as Mesh).material = ShaderMaterial(
            "void main() { gl_Position = vec4( position, 1.0 ); }",
            """
                void main() {
                    gl_FragColor = vec4( 3.0, 1.0, 0.25, 1.0 );
                    #include <tonemapping_fragment>
                }
            """.trimIndent(),
        )
        renderer.toneMapping = ToneMapping.Neutral
        renderer.render(scene, camera)
        assertEquals(listOf(249, 119, 71, 255), read(gl))
    }

    @Test
    fun ambientLightIsLambertian() = withScene { renderer, gl, scene, _, camera ->
        renderer.render(scene, camera)
        assertGray(0, read(gl))
        val ambient = AmbientLight(Color(1.0, 1.0, 1.0), PI)
        scene.add(ambient)
        renderer.render(scene, camera)
        assertGray(255, read(gl))
        // Intensity 1 gives 1 / PI in linear space, 153 in sRGB.
        ambient.intensity = 1.0
        renderer.render(scene, camera)
        assertGray(153, read(gl))
    }

    @Test
    fun probesSumWorldSpaceIrradianceAndStopContributingWhenRemoved() = withScene { renderer, gl, scene, _, camera ->
        val sh = SphericalHarmonics3().apply { coefficients[2].setScalar(1.0) }
        val probe = LightProbe(sh, 0.25)
        val second = LightProbe(sh, 0.75)
        scene.add(probe)
        scene.add(second)

        renderer.render(scene, camera)
        val expected = (255 * Color().setScalar(sh.getIrradianceAt(Vector3(0.0, 0.0, 1.0), Vector3()).x / PI)
            .convertLinearToSRGB().r).toInt()
        assertGray(expected, read(gl))

        // Rotating the view changes the view-space normal but leaves the world-space lighting intact.
        camera.rotateY(PI / 6)
        renderer.render(scene, camera)
        assertGray(expected, read(gl))

        scene.remove(probe)
        scene.remove(second)
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun directionalLightsFollowLambertsCosineLaw() = withScene { renderer, gl, scene, _, camera ->
        val light = DirectionalLight(Color(1.0, 1.0, 1.0), PI).apply { position.set(0.0, 0.0, 1.0) }
        scene.add(light)
        renderer.render(scene, camera)
        assertGray(255, read(gl))
        // At 45 degrees, cos = 0.707 in linear space, 219 in sRGB.
        light.position.set(1.0, 0.0, 1.0)
        renderer.render(scene, camera)
        assertGray(219, read(gl))
        light.position.set(0.0, 0.0, -1.0)
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun unsupportedObjectsLogAnErrorOncePerTypeAcrossFrames() = withScene { renderer, _, scene, _, camera ->
        val errors = mutableListOf<String>()
        val writers = Logger.config.logWriterList
        val severity = Logger.config.minSeverity
        Logger.setMinSeverity(Severity.Error)
        Logger.setLogWriters(object : LogWriter() {
            override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                if (severity == Severity.Error && tag == "engine:render:gl/WebGLRenderer") errors.add(message)
            }
        })
        try {
            val spot = SpotLight().apply { map = Uint8DataTexture(byteArrayOf(-1, -1, -1, -1), 1, 1) }
            scene.add(spot)
            renderer.render(scene, camera)
            assertTrue(errors.isEmpty())

            val mesh = scene.children.first() as Mesh
            val skinned = SkinnedMesh(mesh.geometry, mesh.material).apply { frustumCulled = false }
            scene.add(ProjectorLight(), ProjectorLight(), IESSpotLight(), ClippingGroup(), skinned)
            repeat(2) { renderer.render(scene, camera) }

            val types = errors.map { it.removePrefix("WebGLRenderer: ").substringBefore(' ') }
            assertEquals(listOf("ClippingGroup", "IESSpotLight", "ProjectorLight", "SkinnedMesh"), types.sorted())
        } finally {
            Logger.setLogWriters(writers)
            Logger.setMinSeverity(severity)
        }
    }

    @Test
    fun spotLightUsesTargetAndRange() = withScene { renderer, gl, scene, _, camera ->
        val light = SpotLight(intensity = PI, decay = 0.0).apply {
            position.set(0.0, 0.0, 1.0)
        }
        scene.add(light)
        scene.add(light.target)
        renderer.render(scene, camera)
        assertGray(255, read(gl))

        light.distance = 0.5
        renderer.render(scene, camera)
        assertGray(0, read(gl))

        light.distance = 0.0
        light.target.position.set(1.0, 0.0, 1.0)
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun spotLightMapsProjectWithoutShadowsAndTrackMapAndTargetChanges() = withScene { renderer, gl, scene, _, camera ->
        val redGreen = Uint8DataTexture(byteArrayOf(-1, 0, 0, -1, 0, -1, 0, -1), 2, 1)
        val blue = Uint8DataTexture(byteArrayOf(0, 0, -1, -1), 1, 1)
        val spot = SpotLight(intensity = PI, decay = 0.0).apply {
            position.z = 3.0
            map = redGreen
        }
        val second = SpotLight(intensity = PI, decay = 0.0).apply { position.z = 3.0 }
        scene.add(spot, second, spot.target)
        renderer.render(scene, camera)
        assertTrue(read(gl, x = 8)[0] >= 250)
        assertTrue(read(gl, x = 24)[1] >= 250)

        second.map = blue
        renderer.render(scene, camera)
        val left = read(gl, x = 8)
        val right = read(gl, x = 24)
        assertTrue(left[0] > 240 && left[1] == 0 && left[2] > 240, "Expected red plus blue, got $left")
        assertTrue(right[0] == 0 && right[1] > 240 && right[2] > 240, "Expected green plus blue, got $right")

        scene.remove(second)
        spot.target.position.x = 2.0
        renderer.render(scene, camera)
        val shifted = read(gl, x = 24)
        assertTrue(shifted[0] > 240 && shifted[1] == 0 && shifted[2] == 0, "Expected shifted red projection, got $shifted")

        val shadowCamera = spot.shadow.camera as PerspectiveCamera
        shadowCamera.near = 4.0
        shadowCamera.updateProjectionMatrix()
        renderer.render(scene, camera)
        val outside = read(gl, x = 24)
        assertTrue(outside[0] > 240 && outside[0] == outside[1] && outside[1] == outside[2])

        shadowCamera.near = 0.5
        shadowCamera.updateProjectionMatrix()
        spot.map = null
        renderer.render(scene, camera)
        assertEquals(outside, read(gl, x = 24))
    }

    @Test
    fun standardAndPhysicalMaterialsUseGgxForDirectLight() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        val material = MeshStandardMaterial().apply { metalness = 1.0 }
        mesh.material = material
        scene.add(DirectionalLight(intensity = PI).apply { position.set(0.0, 0.0, 1.0) })
        // A white metal at normal incidence and roughness 1 has V = 0.25 and D = 1 / PI.
        renderer.render(scene, camera)
        assertGray(137, read(gl))

        val physical = MeshPhysicalMaterial(Color(0.0, 0.0, 0.0))
        mesh.material = physical
        // Default dielectric F0 = 0.04, so the linear reflection is 0.01.
        renderer.render(scene, camera)
        assertGray(25, read(gl))
        physical.specularIntensity = 0.0
        renderer.render(scene, camera)
        assertGray(0, read(gl))

        physical.clearcoat = 1.0
        physical.clearcoatRoughness = 1.0
        renderer.render(scene, camera)
        assertGray(25, read(gl))
    }

    @Test
    fun standardMaterialSamplesRoughnessAndMetalnessChannels() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(FloatArray(6), 2))
        mesh.material = MeshStandardMaterial().apply {
            metalness = 1.0
            roughnessMap = Uint8DataTexture(byteArrayOf(0, -1, 0, -1), 1, 1)
            metalnessMap = Uint8DataTexture(byteArrayOf(0, 0, -1, -1), 1, 1)
        }
        scene.add(DirectionalLight(intensity = PI).apply { position.set(0.0, 0.0, 1.0) })
        renderer.render(scene, camera)
        assertGray(137, read(gl))
    }

    @Test
    fun rectAreaLightUsesLtcAndEmitsFromItsFront() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.material = MeshStandardMaterial().apply { metalness = 1.0 }
        val light = RectAreaLight(width = 2.0, height = 2.0).apply { position.z = 1.0 }
        scene.add(light)
        renderer.render(scene, camera)
        val lit = read(gl)
        assertTrue(lit[0] > 30 && lit[0] == lit[1] && lit[1] == lit[2], "Expected LTC specular response, got $lit")

        light.rotation.y = PI
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun shadowDepthViewsShareTheAtlasAndReportTheirOwnNormalizedBounds() = withScene { renderer, _, scene, _, camera ->
        val directional = DirectionalLight().apply {
            castShadow = true
            shadow.mapSize.set(32.0, 64.0)
        }
        val spot = SpotLight().apply {
            castShadow = true
            shadow.mapSize.set(32.0, 32.0)
        }
        scene.add(directional, spot)
        val directionalBounds = Vector4()
        val spotBounds = Vector4()
        assertNull(renderer.shadowMap.getDepthView(directional, directionalBounds))
        renderer.shadowMap.enabled = true
        renderer.render(scene, camera)

        val atlas = assertNotNull(renderer.shadowMap.getDepthView(directional, directionalBounds))
        assertSame(atlas, renderer.shadowMap.getDepthView(spot, spotBounds))
        assertEquals(Vector4(0.0, 0.0, 0.5, 1.0), directionalBounds)
        assertEquals(Vector4(0.5, 0.0, 0.5, 0.5), spotBounds)

        renderer.shadowMap.enabled = false
        renderer.render(scene, camera)
        assertNull(renderer.shadowMap.getDepthView(spot, spotBounds))
    }

    @Test
    fun directionalSpotAndPointLightsCastShadows() = withScene { renderer, gl, scene, _, camera ->
        val receiver = scene.children.first()
        receiver.receiveShadow = true
        camera.position.set(3.0, 0.0, 3.0)
        camera.lookAt(Vector3())
        val box = Mesh(BoxGeometry(0.4, 0.4, 0.4), MeshBasicMaterial()).apply {
            position.z = 0.65
            castShadow = true
        }
        scene.add(box)
        val directional = DirectionalLight(intensity = PI)
        val spot = SpotLight(intensity = PI, decay = 0.0).apply {
            map = Uint8DataTexture(byteArrayOf(-1, 0, 0, -1), 1, 1)
        }
        val point = PointLight(intensity = PI, decay = 0.0)
        for (shadow in listOf(directional.shadow, spot.shadow, point.shadow)) {
            shadow.mapSize.set(128.0, 128.0)
            shadow.radius = 0.0
        }

        for (light in listOf(directional, spot, point)) {
            light.position.set(0.0, 0.0, 3.0)
            light.castShadow = true
            scene.add(light)
            renderer.shadowMap.enabled = false
            renderer.render(scene, camera)
            val lit = read(gl)
            assertTrue(lit[0] > 220)
            if (light === spot) assertEquals(listOf(0, 0), lit.subList(1, 3))
            renderer.shadowMap.enabled = true
            renderer.render(scene, camera)
            assertGray(0, read(gl))
            receiver.receiveShadow = false
            renderer.render(scene, camera)
            assertTrue(read(gl)[0] > 220)
            receiver.receiveShadow = true
            scene.remove(light)
        }
    }

    @Test
    fun shadowMaterialOverlaysOnlyTheShadowAndSupportsManualUpdates() = withScene { renderer, gl, scene, _, camera ->
        scene.background = Color(1.0, 1.0, 1.0)
        val receiver = scene.children.first() as Mesh
        receiver.material = ShadowMaterial()
        receiver.receiveShadow = true
        camera.position.set(3.0, 0.0, 3.0)
        camera.lookAt(Vector3())
        val box = Mesh(BoxGeometry(0.4, 0.4, 0.4), MeshBasicMaterial()).apply {
            position.z = 0.65
            castShadow = true
        }
        scene.add(box)
        val light = DirectionalLight().apply {
            position.z = 3.0
            castShadow = true
            shadow.mapSize.set(128.0, 128.0)
        }
        scene.add(light)
        renderer.shadowMap.enabled = true
        renderer.shadowMap.type = ShadowMapType.Basic
        renderer.shadowMap.autoUpdate = false
        renderer.shadowMap.needsUpdate = true
        renderer.render(scene, camera)
        assertGray(0, read(gl))

        box.position.x = 2.0
        renderer.render(scene, camera)
        assertGray(0, read(gl))
        renderer.shadowMap.needsUpdate = true
        renderer.render(scene, camera)
        assertGray(255, read(gl))
    }

    @Test
    fun vsmFiltersDepthMomentsAndSkipsPointLights() = withScene { renderer, gl, scene, _, camera ->
        scene.children.first().receiveShadow = true
        camera.position.set(3.0, 0.0, 3.0)
        camera.lookAt(Vector3())
        scene.add(Mesh(BoxGeometry(0.4, 0.4, 0.4), MeshBasicMaterial()).apply {
            position.z = 0.65
            castShadow = true
        })
        val directional = DirectionalLight(intensity = PI).apply {
            position.set(0.0, 0.0, 3.0)
            castShadow = true
            shadow.mapSize.set(128.0, 128.0)
            shadow.bias = -0.00005
            shadow.radius = 0.0
            shadow.blurSamples = 1
        }
        scene.add(directional)
        renderer.shadowMap.type = ShadowMapType.VSM
        renderer.shadowMap.enabled = true
        renderer.render(scene, camera)
        assertGray(0, read(gl))
        assertTrue(read(gl, 22)[0] > 240)

        directional.shadow.radius = 4.0
        directional.shadow.blurSamples = 8
        renderer.render(scene, camera)
        val penumbra = (13..21).map { read(gl, it)[0] }
        assertTrue(penumbra.any { it in 20..220 }, "Expected fractional VSM coverage, got $penumbra")

        scene.remove(directional)
        val spot = SpotLight(intensity = PI, decay = 0.0).apply {
            position.set(0.0, 0.0, 3.0)
            castShadow = true
            shadow.mapSize.set(128.0, 128.0)
            shadow.radius = 0.0
        }
        scene.add(spot)
        renderer.render(scene, camera)
        assertGray(0, read(gl))
        scene.remove(spot)
        scene.add(PointLight(intensity = PI, decay = 0.0).apply {
            position.set(0.0, 0.0, 3.0)
            castShadow = true
        })
        renderer.render(scene, camera)
        assertTrue(read(gl)[0] > 240)
    }

    @Test
    fun pmremPanoramaUsesSceneIntensityAndMaterialOverride() = withScene { renderer, gl, scene, _, camera ->
        val material = MeshStandardMaterial()
        (scene.children.first() as Mesh).material = material
        val source = Uint8DataTexture(byteArrayOf(-1, 0, 0, -1, -1, 0, 0, -1), 2, 1)
        val generator = PMREMGenerator(renderer)
        val environment = generator.fromEquirectangular(source, 32)
        try {
            scene.environment = environment.texture
            renderer.render(scene, camera)
            val lit = read(gl)
            assertTrue(lit[0] > 240 && lit[1] == 0 && lit[2] == 0, "Expected red environment light, got $lit")

            scene.environmentIntensity = 0.0
            renderer.render(scene, camera)
            assertGray(0, read(gl))
            material.envMap = environment.texture
            material.envMapIntensity = 0.25
            renderer.render(scene, camera)
            val overridden = read(gl)
            assertTrue(overridden[0] in 130..140 && overridden[1] == 0, "Expected reduced red environment light, got $overridden")
        } finally {
            environment.dispose()
            generator.dispose()
        }
    }

    @Test
    fun legacyCubemapIsPrefilteredBeforeTheFirstDraw() = withScene { renderer, gl, scene, _, camera ->
        val red = Uint8DataTexture(byteArrayOf(-1, 0, 0, -1), 1, 1)
        val material = MeshBasicMaterial().apply { envMap = CubeTexture(Array(6) { red }) }
        (scene.children.first() as Mesh).material = material
        renderer.render(scene, camera)
        assertEquals(listOf(255, 0, 0, 255), read(gl))
    }

    @Test
    fun cubemapEnvironmentIsRegeneratedWhenItsSourceIsMarkedUpdated() = withScene { renderer, gl, scene, _, camera ->
        val metal = MeshStandardMaterial().apply {
            roughness = 0.0
            metalness = 1.0
        }
        (scene.children.first() as Mesh).material = metal
        val dark = Uint8DataTexture(byteArrayOf(0, 0, 0, -1), 1, 1)
        val front = Uint8DataTexture(byteArrayOf(-1, 0, 0, -1), 1, 1)
        val cube = CubeTexture(arrayOf(dark, dark, dark, dark, front, dark))
        scene.environment = cube
        renderer.render(scene, camera)
        val red = read(gl)
        assertTrue(red[0] > 170 && red[1] == 0, "Expected the positive Z face, got $red")

        front.data[0] = 0
        front.data[1] = -1
        front.markUpdated()
        cube.markUpdated()
        renderer.render(scene, camera)
        val green = read(gl)
        assertTrue(green[1] > 170 && green[0] == 0, "Expected the updated positive Z face, got $green")
        cube.dispose()
    }

    @Test
    fun pmremSceneCapturePrefiltersReflectionsAndRotatesEnvironment() = withScene { renderer, gl, scene, _, camera ->
        val source = Scene()
        source.add(Mesh(BoxGeometry(0.5, 0.5, 0.5), MeshBasicMaterial(0xff0000)).apply { position.z = 2.0 })
        val generator = PMREMGenerator(renderer)
        val environment = generator.fromScene(source, 32)
        try {
            val metal = MeshStandardMaterial().apply {
                roughness = 0.0
                metalness = 1.0
            }
            (scene.children.first() as Mesh).material = metal
            scene.environment = environment.texture
            renderer.render(scene, camera)
            val sharp = read(gl)
            assertTrue(sharp[0] > 150 && sharp[1] == 0, "Expected a red mirror reflection, got $sharp")
            metal.roughness = 1.0
            renderer.render(scene, camera)
            val rough = read(gl)
            assertTrue(rough[0] < sharp[0] / 2 && rough[1] == 0, "Expected a filtered reflection, got $rough")
            metal.roughness = 0.0
            scene.environmentRotation.y = PI
            renderer.render(scene, camera)
            assertGray(0, read(gl))
        } finally {
            environment.dispose()
            generator.dispose()
        }
    }

    @Test
    fun pmremSceneGaussianBlurSpreadsBrightFeaturesAtMipZero() = withScene { renderer, gl, scene, _, camera ->
        val source = Scene()
        source.add(Mesh(BoxGeometry(0.5, 0.5, 0.5), MeshBasicMaterial(0xff0000)).apply { position.z = 2.0 })
        val generator = PMREMGenerator(renderer)
        val sharp = generator.fromScene(source, 64)
        val blurred = generator.fromScene(source, 64, sigma = 0.3)
        try {
            (scene.children.first() as Mesh).material = MeshStandardMaterial().apply {
                roughness = 0.0
                metalness = 1.0
            }
            scene.environment = sharp.texture
            renderer.render(scene, camera)
            val sharpPeak = read(gl)[0]
            scene.environment = blurred.texture
            renderer.render(scene, camera)
            val blurredPeak = read(gl)[0]
            assertTrue(blurredPeak in 40 until sharpPeak - 20, "Expected the peak to spread, got $sharpPeak and $blurredPeak")

            scene.environmentRotation.y = 0.35
            renderer.render(scene, camera)
            val blurredOffAxis = read(gl)[0]
            scene.environment = sharp.texture
            renderer.render(scene, camera)
            assertTrue(blurredOffAxis > read(gl)[0] + 20, "Expected radiance outside the original highlight")
        } finally {
            sharp.dispose()
            blurred.dispose()
            generator.dispose()
        }
    }

    @Test
    fun transmissionReadsOpaqueGeometryAndAttenuatesThroughThickness() = withScene { renderer, gl, scene, _, camera ->
        val glass = scene.children.first() as Mesh
        val material = MeshPhysicalMaterial().apply {
            transmission = 1.0
            roughness = 0.1
            ior = 1.0
            thickness = 1.0
            attenuationDistance = 1.0
            attenuationColor.set(0.25, 1.0, 0.25)
        }
        glass.material = material
        val background = Mesh(glass.geometry, MeshBasicMaterial()).apply { position.z = -0.5 }
        scene.add(background)
        renderer.render(scene, camera)
        val transmitted = read(gl)
        assertTrue(transmitted[0] in 130..142 && transmitted[1] > 245, "Expected attenuated light, got $transmitted")

        glass.geometry.setAttribute("uv", Float32BufferAttribute(FloatArray(6), 2))
        material.side = Side.Double
        material.thicknessMap = Uint8DataTexture(byteArrayOf(-1, 0, -1, -1), 1, 1)
        renderer.render(scene, camera)
        assertGray(255, read(gl))
        material.transmissionMap = Uint8DataTexture(byteArrayOf(0, -1, -1, -1), 1, 1)
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun iridescenceUsesFilmThicknessAndStrengthMaps() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(FloatArray(6), 2))
        val material = MeshPhysicalMaterial(Color(0.0, 0.0, 0.0)).apply {
            roughness = 0.7
            iridescence = 1.0
        }
        mesh.material = material
        scene.add(DirectionalLight(intensity = 4 * PI).apply { position.set(0.0, 0.0, 1.0) })
        renderer.render(scene, camera)
        val film = read(gl)
        assertTrue(film.take(3).distinct().size > 1, "Expected colored interference, got $film")

        material.iridescenceThicknessMap = Uint8DataTexture(byteArrayOf(-1, 0, -1, -1), 1, 1)
        renderer.render(scene, camera)
        assertTrue(read(gl) != film)
        material.iridescenceMap = Uint8DataTexture(byteArrayOf(0, -1, -1, -1), 1, 1)
        renderer.render(scene, camera)
        val withoutFilm = read(gl)
        assertGray(withoutFilm[0], withoutFilm)
    }

    @Test
    fun anisotropyRotatesTheHighlightAndReadsTheDirectionMap() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), 2))
        val material = MeshPhysicalMaterial().apply {
            metalness = 1.0
            roughness = 0.35
            anisotropy = 0.9
        }
        mesh.material = material
        scene.add(DirectionalLight(intensity = PI).apply { position.set(0.7, 0.0, 1.0) })
        renderer.render(scene, camera)
        val alongX = read(gl)[0]
        material.anisotropyRotation = PI / 2
        renderer.render(scene, camera)
        val alongY = read(gl)[0]
        assertTrue(alongX > alongY + 10, "Expected directional GGX response, got $alongX and $alongY")

        material.anisotropyRotation = 0.0
        material.anisotropyMap = Uint8DataTexture(byteArrayOf(-128, -1, -1, -1), 1, 1)
        renderer.render(scene, camera)
        assertTrue(abs(read(gl)[0] - alongY) <= 2)
    }

    @Test
    fun depthAndDistanceWriteUnencodedChannels() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        camera.near = 0.1
        camera.far = 2.0
        camera.updateProjectionMatrix()
        val depth = MeshDepthMaterial()
        mesh.material = depth
        renderer.render(scene, camera)
        assertGray(134, read(gl))
        depth.depthPacking = DepthPacking.RGBA
        renderer.render(scene, camera)
        val rgba = read(gl)
        val decoded = rgba[0] / 256.0 + rgba[1] / 65536.0 + rgba[2] / 16777216.0 + rgba[3] / 4278190080.0
        assertTrue(abs(decoded - 0.9 / 1.9) < 1e-4, "Unexpected packed depth: $rgba")

        mesh.material = MeshDistanceMaterial().apply {
            referencePosition.z = 1.0
            nearDistance = 0.0
            farDistance = 2.0
        }
        renderer.render(scene, camera)
        val distance = read(gl)
        assertTrue(distance[0] in 127..129 && distance[1] == 0 && distance[2] == 0)
    }

    @Test
    fun surfaceMapsChangeTheShadedResult() = withScene { renderer, gl, scene, material, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), 2))
        fun gray(value: Int) = value.toByte().let { Uint8DataTexture(byteArrayOf(it, it, it, -1), 1, 1) }

        // Without lights, only the emissive color, scaled by its map, reaches the output. Data textures have no
        // color space, so the texel is the linear value 0.5, which encodes to sRGB 188.
        material.color.set(0.0, 0.0, 0.0)
        material.emissive.set(1.0, 1.0, 1.0)
        material.emissiveMap = gray(128)
        renderer.render(scene, camera)
        assertGray(188, read(gl))

        // Basic: lightMap × intensity / π, then half-strength occlusion of a black AO texel.
        val basic = MeshBasicMaterial().apply {
            lightMap = gray(255)
            lightMapIntensity = PI
            aoMap = gray(0)
            aoMapIntensity = 0.5
        }
        mesh.material = basic
        renderer.render(scene, camera)
        assertGray(188, read(gl))

        basic.transparent = true
        basic.alphaMap = gray(0)
        renderer.render(scene, camera)
        assertGray(0, read(gl))

        // Displacing the triangle behind the camera leaves only the cleared background.
        basic.alphaMap = null
        basic.transparent = false
        mesh.material = MeshNormalMaterial().apply { displacementMap = gray(255); displacementScale = 5.0 }
        renderer.render(scene, camera)
        assertGray(0, read(gl))
    }

    @Test
    fun matcapAndToonSampleTheirOwnLightingTextures() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), 2))
        mesh.material = MeshMatcapMaterial().apply {
            matcap = Uint8DataTexture(byteArrayOf(0, -1, 0, -1), 1, 1)
            normalMap = Uint8DataTexture(byteArrayOf(-128, -128, -1, -1), 1, 1)
        }
        renderer.render(scene, camera)
        assertEquals(listOf(0, 255, 0, 255), read(gl))

        mesh.material = MeshToonMaterial().apply {
            gradientMap = Uint8DataTexture(byteArrayOf(-128, 0, 0, -1), 1, 1)
        }
        scene.add(DirectionalLight(intensity = PI).apply { position.set(1.0, 0.0, 1.0) })
        renderer.render(scene, camera)
        assertGray(188, read(gl))
    }

    @Test
    fun physicalLayerMapsAndDispersionComposeWithDirectLight() = withScene { renderer, gl, scene, _, camera ->
        val mesh = scene.children.first() as Mesh
        mesh.geometry.setAttribute("uv", Float32BufferAttribute(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), 2))
        val white = Uint8DataTexture(byteArrayOf(-1, -1, -1, -1), 1, 1)
        val material = MeshPhysicalMaterial().apply {
            clearcoat = 0.8
            clearcoatMap = white
            clearcoatRoughness = 0.5
            clearcoatRoughnessMap = white
            clearcoatNormalMap = Uint8DataTexture(byteArrayOf(-128, -128, -1, -1), 1, 1)
            sheen = 0.7
            sheenColor.set(1.0, 0.4, 0.2)
            sheenColorMap = white
            sheenRoughnessMap = white
            specularColorMap = white
            specularIntensityMap = white
            diffuseRoughness = 0.6
            diffuseRoughnessMap = white
            retroreflectivity = 0.4
            transmission = 0.35
            thickness = 0.3
            dispersion = 0.5
        }
        mesh.material = material
        scene.background = Color(0.1, 0.2, 0.3)
        scene.add(DirectionalLight(intensity = 0.5).apply { position.set(1.0, 0.0, 1.0) })
        renderer.render(scene, camera)
        val shaded = read(gl)
        assertTrue(shaded.take(3).all { it in 20..245 }, "Expected a finite shaded result, got $shaded")
    }

    @Test
    fun blinnPhongSpecularMatchesThreeJs() = withScene { renderer, gl, scene, material, camera ->
        material.color.set(0.0, 0.0, 0.0)
        material.specular.set(1.0, 1.0, 1.0)
        material.shininess = 2.0
        scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), PI).apply { position.set(0.0, 0.0, 1.0) })
        // F = 1, G = 0.25, D = (2 * 0.5 + 1) / PI, irradiance = PI, so 0.5 in linear space, 188 in sRGB.
        renderer.render(scene, camera)
        assertGray(188, read(gl))
    }

    @Test
    fun doubleSidedMaterialsLightBackFacesWithFlippedNormals() = withScene { renderer, gl, scene, material, camera ->
        scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), PI).apply { position.set(0.0, 0.0, -1.0) })
        camera.position.z = -1.0
        camera.lookAt(Vector3())
        renderer.render(scene, camera)
        assertGray(0, read(gl))
        material.side = Side.Double
        renderer.render(scene, camera)
        assertGray(255, read(gl))
        material.flatShading = true
        renderer.render(scene, camera)
        assertGray(255, read(gl))
    }
}
