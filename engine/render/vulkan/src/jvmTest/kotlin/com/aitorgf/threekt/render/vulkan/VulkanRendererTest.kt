package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.LineSegments
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.objects.Points
import com.aitorgf.threekt.scenes.Fog
import com.aitorgf.threekt.scenes.Scene
import com.aitorgf.threekt.textures.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Draws small scenes off screen with [LwjglVulkanContext] and checks their pixels. The tests prefer Mesa's
 * software renderer, set by the build, and are skipped when no Vulkan 1.3 device is available.
 */
class VulkanRendererTest {
    private val size = 64

    private fun render(build: (Scene, VulkanRenderer) -> OrthographicCamera?): Pixels? {
        val context = try {
            LwjglVulkanContext(size, size)
        } catch (error: Throwable) {
            System.err.println("Skipping the Vulkan rendering test: ${error.message}")
            return null
        }
        try {
            val renderer = VulkanRenderer(context)
            val scene = Scene()
            val camera = build(scene, renderer) ?: OrthographicCamera(-1.0, 1.0, 1.0, -1.0, 0.1, 10.0).apply { position.z = 5.0 }
            renderer.render(scene, camera)
            val pixels = ByteArray(size * size * 4)
            context.readPixels(0, 0, size, size, pixels)
            renderer.dispose()
            return Pixels(pixels, size)
        } finally {
            context.dispose()
        }
    }

    /** RGBA bytes of the color image, row by row from the top. */
    private class Pixels(val data: ByteArray, val size: Int) {
        operator fun get(x: Int, y: Int): IntArray {
            val o = (y * size + x) * 4
            return IntArray(4) { data[o + it].toInt() and 0xff }
        }
    }

    private fun assertColor(expected: IntArray, actual: IntArray, tolerance: Int = 2, message: String = "") {
        assertTrue(
            expected.indices.all { abs(expected[it] - actual[it]) <= tolerance },
            "$message: expected ${expected.toList()} but was ${actual.toList()}",
        )
    }

    @Test
    fun clearsToTheSrgbEncodedClearColor() {
        val pixels = render { _, renderer ->
            renderer.setClearColor(Color(0.5, 0.0, 1.0))
            null
        } ?: return
        // 0.5 in linear sRGB encodes to 188.
        assertColor(intArrayOf(188, 0, 255, 255), pixels[10, 10])
    }

    @Test
    fun drawsFrontFacesUpright() {
        val pixels = render { scene, _ ->
            // A plane in the upper half of the view, facing the camera.
            scene.add(Mesh(PlaneGeometry(2.0, 1.0), MeshBasicMaterial(Color(0.0, 1.0, 0.0))).apply { position.y = 0.5 })
            null
        } ?: return
        assertColor(intArrayOf(0, 255, 0, 255), pixels[32, 10], message = "top half")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[32, 54], message = "bottom half")
    }

    @Test
    fun cullsBackFaces() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 1.0, 1.0))).apply { rotation.y = PI })
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 0.0, 0.0)).apply { side = Side.Back }).apply {
                rotation.y = PI
                position.x = 1.5
            })
            null
        } ?: return
        assertColor(intArrayOf(0, 0, 0, 255), pixels[10, 32], message = "front side seen from behind")
        assertColor(intArrayOf(255, 0, 0, 255), pixels[60, 32], message = "back side seen from behind")
    }

    @Test
    fun mirroredObjectsKeepTheirFrontFaces() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 1.0, 1.0))).apply { scale.x = -1.0 })
            null
        } ?: return
        assertColor(intArrayOf(255, 255, 255, 255), pixels[32, 32])
    }

    @Test
    fun samplesTexturesWithTheFirstRowAtTheBottom() {
        val data = byteArrayOf(
            -1, 0, 0, -1, 0, -1, 0, -1, // bottom row: red, green
            0, 0, -1, -1, -1, -1, -1, -1, // top row: blue, white
        )
        val pixels = render { scene, _ ->
            val texture = Uint8DataTexture(data, 2, 2).apply {
                magFilter = TextureFilter.Nearest
                minFilter = TextureFilter.Nearest
                generateMipmaps = false
                colorSpace = ColorSpace.SRGB
                markUpdated()
            }
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(map = texture)))
            null
        } ?: return
        assertColor(intArrayOf(255, 0, 0, 255), pixels[10, 54], message = "bottom left")
        assertColor(intArrayOf(0, 255, 0, 255), pixels[54, 54], message = "bottom right")
        assertColor(intArrayOf(0, 0, 255, 255), pixels[10, 10], message = "top left")
        assertColor(intArrayOf(255, 255, 255, 255), pixels[54, 10], message = "top right")
    }

    @Test
    fun litByDirectionalAndAmbientLights() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshLambertMaterial(Color(1.0, 1.0, 1.0))))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), PI * 0.25).apply { position.set(0.0, 0.0, 1.0) })
            scene.add(AmbientLight(Color(1.0, 1.0, 1.0), PI * 0.25))
            null
        } ?: return
        // Irradiance π/2 times the Lambert BRDF 1/π gives 0.5 in linear sRGB.
        assertColor(intArrayOf(188, 188, 188, 255), pixels[32, 32])
    }

    @Test
    fun phongAddsSpecularHighlights() {
        val lambert = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshLambertMaterial(Color(0.2, 0.2, 0.2))))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), 1.0).apply { position.set(0.0, 0.0, 1.0) })
            null
        } ?: return
        val phong = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshPhongMaterial(Color(0.2, 0.2, 0.2)).apply { specular.set(0.1, 0.1, 0.1) }))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), 1.0).apply { position.set(0.0, 0.0, 1.0) })
            null
        } ?: return
        // Diffuse 0.2 / π = 0.0637 encodes to 71; the orthographic view direction meets the light head on, so
        // Blinn-Phong adds 0.1 · 0.25 · (30 / 2 + 1) / π = 0.1273, and 0.191 encodes to 121.
        assertColor(intArrayOf(71, 71, 71, 255), lambert[32, 32], message = "Lambert")
        assertColor(intArrayOf(121, 121, 121, 255), phong[32, 32], message = "Phong")
    }

    @Test
    fun standardDielectricSplitsLightBetweenDiffuseAndSpecular() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshStandardMaterial(Color(1.0, 1.0, 1.0)).apply {
                roughness = 1.0
                metalness = 0.0
            }))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), PI).apply { position.set(0.0, 0.0, 1.0) })
            null
        } ?: return
        // With light and view along the normal, F = 0.0402 for F0 = 0.04. Diffuse π · (1 / π) · (1 - F) = 0.9598
        // plus GGX specular π · F · V(0.25) · D(1 / π) = 0.0100 gives 0.9699, which encodes to 252.
        assertColor(intArrayOf(252, 252, 252, 255), pixels[32, 32])
    }

    @Test
    fun standardMetalReflectsItsColor() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshStandardMaterial(Color(1.0, 0.5, 0.0)).apply {
                roughness = 0.5
                metalness = 1.0
            }))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), 1.0).apply { position.set(0.0, 0.0, 1.0) })
            scene.add(AmbientLight(Color(1.0, 1.0, 1.0), 1.0))
            null
        } ?: return
        // Metals have no diffuse term, so the ambient light adds nothing. The specular peak is
        // F0 · V(0.25) · D(16 / π) = 1.273 · F0: red saturates and green 0.6367 encodes to 209.
        assertColor(intArrayOf(255, 209, 1, 255), pixels[32, 32])
    }

    @Test
    fun physicalIorChangesTheDielectricReflectance() {
        fun shade(ior: Double) = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshPhysicalMaterial(Color(0.0, 0.0, 0.0)).apply {
                roughness = 0.2
                this.ior = ior
            }))
            scene.add(DirectionalLight(Color(1.0, 1.0, 1.0), 1.0).apply { position.set(0.0, 0.0, 1.0) })
            null
        }?.get(32, 32)
        val low = shade(1.2) ?: return
        val high = shade(2.0) ?: return
        assertTrue(high[0] > low[0] + 20, "ior 2.0 ${high.toList()} vs ior 1.2 ${low.toList()}")
    }

    /** A 2:1 panorama of [width] × [height] linear RGBA texels whose color depends on the column. */
    private fun panorama(width: Int = 8, height: Int = 4, color: (u: Double) -> Color) =
        Float32DataTexture(FloatArray(width * height * 4) { i ->
            val texel = i / 4
            val c = color((texel % width + 0.5) / width)
            when (i % 4) { 0 -> c.r.toFloat(); 1 -> c.g.toFloat(); 2 -> c.b.toFloat(); else -> 1f }
        }, width, height).apply { markUpdated() }

    @Test
    fun standardMaterialsConserveAUniformEnvironment() {
        // A uniform environment survives prefiltering unchanged. Both a white mirror metal and a rough white
        // dielectric then reflect all of it: the DFG terms of specular and diffuse light add up to one.
        fun shade(roughness: Double, metalness: Double, intensity: Double) = render { scene, _ ->
            scene.environment = panorama { Color(0.5, 0.5, 0.5) }
            scene.environmentIntensity = intensity
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshStandardMaterial(Color(1.0, 1.0, 1.0)).apply {
                this.roughness = roughness
                this.metalness = metalness
            }))
            null
        }?.get(32, 32)
        val metal = shade(0.0, 1.0, 1.0) ?: return
        assertColor(intArrayOf(188, 188, 188, 255), metal, message = "white mirror metal")
        assertColor(intArrayOf(188, 188, 188, 255), shade(1.0, 0.0, 1.0)!!, message = "rough white dielectric")
        assertColor(intArrayOf(137, 137, 137, 255), shade(0.0, 1.0, 0.5)!!, message = "half environment intensity")
    }

    @Test
    fun legacyEnvironmentReflectsTheDirectionTowardsTheCamera() {
        // The plane reflects +Z, at the panorama column u = 0.75. Rotating the environment half a turn around
        // Y shows -Z, at u = 0.25, instead.
        fun shade(rotation: Double) = render { scene, _ ->
            val environment = panorama { u -> if (u >= 0.5) Color(1.0, 0.0, 0.0) else Color(0.0, 1.0, 0.0) }
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(0.0, 0.0, 1.0)).apply {
                envMap = environment
                envMapRotation.y = rotation
                combine = CombineOperation.Mix
                reflectivity = 1.0
            }))
            null
        }?.get(32, 32)
        val front = shade(0.0) ?: return
        assertColor(intArrayOf(255, 0, 0, 255), front, message = "+Z")
        assertColor(intArrayOf(0, 255, 0, 255), shade(PI)!!, message = "-Z after a half turn")
    }

    @Test
    fun cubeTextureEnvironmentUsesTheFaceOfTheDirection() {
        val pixels = render { scene, _ ->
            val faces = Array<Texture>(6) { face ->
                Uint8DataTexture(byteArrayOf(if (face == 4) -1 else 0, if (face == 4) 0 else -1, 0, -1), 1, 1).apply { markUpdated() }
            }
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshPhongMaterial(Color(0.0, 0.0, 0.0)).apply {
                envMap = CubeTexture(faces).apply { markUpdated() }
                combine = CombineOperation.Add
                reflectivity = 1.0
            }))
            null
        } ?: return
        // Unlit black Phong plus the +Z face, the fifth image.
        assertColor(intArrayOf(255, 0, 0, 255), pixels[32, 32])
    }

    private fun orthographic() = OrthographicCamera(-1.0, 1.0, 1.0, -1.0, 0.1, 10.0).apply { position.z = 5.0 }

    /** Draws [content] into [target] and returns its pixels as RGBA floats from the bottom row. */
    private fun VulkanRenderer.renderInto(target: VulkanRenderTarget, content: Scene): FloatArray {
        setRenderTarget(target)
        render(content, orthographic())
        setRenderTarget(null)
        return FloatArray(target.width * target.height * 4).also { readRenderTargetPixels(target, 0, 0, target.width, target.height, it) }
    }

    private fun assertTexel(expected: List<Double>, pixels: FloatArray, index: Int, message: String) {
        val actual = (0 until 4).map { pixels[index * 4 + it].toDouble() }
        assertTrue(expected.indices.all { abs(expected[it] - actual[it]) < 1e-3 }, "$message: expected $expected but was $actual")
    }

    @Test
    fun renderTargetsHoldLinearColorsFromTheBottomRow() {
        var pixels: FloatArray? = null
        var resized: FloatArray? = null
        render { _, renderer ->
            val target = VulkanRenderTarget(4, 4, TextureDataType.Float)
            val content = Scene().apply {
                add(Mesh(PlaneGeometry(2.0, 1.0), MeshBasicMaterial(Color(0.5, 0.25, 0.0))).apply { position.y = 0.5 })
            }
            renderer.setClearColor(Color(0.0, 0.0, 0.5))
            pixels = renderer.renderInto(target, content)
            target.setSize(2, 2)
            resized = renderer.renderInto(target, content)
            target.dispose()
            null
        } ?: return
        // Neither the clear color nor the plane is sRGB-encoded, and the first row is the bottom of the view.
        val original = pixels!!
        val smaller = resized!!
        assertTexel(listOf(0.0, 0.0, 0.5, 1.0), original, 0, "bottom row")
        assertTexel(listOf(0.5, 0.25, 0.0, 1.0), original, 15, "top row")
        assertTexel(listOf(0.0, 0.0, 0.5, 1.0), smaller, 0, "bottom row after setSize")
        assertTexel(listOf(0.5, 0.25, 0.0, 1.0), smaller, 3, "top row after setSize")
    }

    @Test
    fun renderTargetsKeepFrontFacesAndFlatNormals() {
        var pixels: FloatArray? = null
        render { _, renderer ->
            val content = Scene().apply { add(Mesh(PlaneGeometry(2.0, 2.0), MeshNormalMaterial().apply { flatShading = true })) }
            pixels = renderer.renderInto(VulkanRenderTarget(4, 4, TextureDataType.HalfFloat), content)
            null
        } ?: return
        assertTexel(listOf(0.5, 0.5, 1.0, 1.0), pixels!!, 5, "flat normal facing the camera")
    }

    @Test
    fun renderTargetDepthBufferIsOptional() {
        fun shade(depthBuffer: Boolean): FloatArray? {
            var pixels: FloatArray? = null
            render { _, renderer ->
                val content = Scene().apply {
                    add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 0.0, 0.0))).apply { position.z = 1.0; renderOrder = 0 })
                    add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(0.0, 0.0, 1.0))).apply { renderOrder = 1 })
                }
                pixels = renderer.renderInto(VulkanRenderTarget(2, 2, TextureDataType.Float, depthBuffer = depthBuffer), content)
                null
            }
            return pixels
        }
        val withDepth = shade(true) ?: return
        assertTexel(listOf(1.0, 0.0, 0.0, 1.0), withDepth, 0, "the nearer plane hides the later one")
        assertTexel(listOf(0.0, 0.0, 1.0, 1.0), shade(false)!!, 0, "without depth the later plane covers it")
    }

    @Test
    fun renderTargetTexturesKeepTheOrientationOfTheView() {
        val pixels = render { scene, renderer ->
            val target = VulkanRenderTarget(16, 16)
            renderer.setClearColor(Color(1.0, 0.0, 0.0))
            renderer.renderInto(target, Scene().apply {
                add(Mesh(PlaneGeometry(2.0, 1.0), MeshBasicMaterial(Color(0.0, 1.0, 0.0))).apply { position.y = 0.5 })
            })
            renderer.setClearColor(Color(0.0, 0.0, 0.0))
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 1.0, 1.0)).apply { map = target.texture }))
            null
        } ?: return
        assertColor(intArrayOf(0, 255, 0, 255), pixels[32, 10], message = "top half")
        assertColor(intArrayOf(255, 0, 0, 255), pixels[32, 54], message = "bottom half")
    }

    @Test
    fun renderTargetsDrawnInTheFrameCanBeEnvironments() {
        // The target is drawn in the open frame and prefiltered right away, so its draws must run first.
        val pixels = render { scene, renderer ->
            val target = VulkanRenderTarget(64, 32, TextureDataType.HalfFloat)
            renderer.setClearColor(Color(0.5, 0.5, 0.5))
            renderer.setRenderTarget(target)
            renderer.render(Scene(), orthographic())
            renderer.setRenderTarget(null)
            renderer.setClearColor(Color(0.0, 0.0, 0.0))
            scene.environment = target.texture
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshStandardMaterial(Color(1.0, 1.0, 1.0)).apply {
                roughness = 0.0
                metalness = 1.0
            }))
            null
        } ?: return
        assertColor(intArrayOf(188, 188, 188, 255), pixels[32, 32])
    }

    @Test
    fun normalMaterialFacesTheCamera() {
        for (flat in listOf(false, true)) {
            val pixels = render { scene, _ ->
                scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshNormalMaterial().apply { flatShading = flat }))
                null
            } ?: return
            assertColor(intArrayOf(128, 128, 255, 255), pixels[32, 32], message = "flatShading = $flat")
        }
    }

    @Test
    fun doubleSidedNormalsFlipOnBackFaces() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshNormalMaterial().apply { side = Side.Double }).apply { rotation.y = PI })
            null
        } ?: return
        assertColor(intArrayOf(128, 128, 255, 255), pixels[32, 32])
    }

    @Test
    fun blendsTransparentMaterials() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 0.0, 0.0)).apply {
                transparent = true
                opacity = 0.5
            }))
            null
        } ?: return
        assertColor(intArrayOf(128, 0, 0, 255), pixels[32, 32])
    }

    @Test
    fun drawsPointsAndLines() {
        val pixels = render { scene, _ ->
            val point = BufferGeometry().setAttribute("position", Float32BufferAttribute(floatArrayOf(-0.5f, 0.5f, 0f), 3))
            scene.add(Points(point, PointsMaterial(Color(1.0, 1.0, 0.0)).apply { size = 8.0; sizeAttenuation = false }))
            val line = BufferGeometry().setAttribute("position", Float32BufferAttribute(floatArrayOf(-1f, -0.5f, 0f, 1f, -0.5f, 0f), 3))
            scene.add(LineSegments(line, LineBasicMaterial(Color(0.0, 1.0, 1.0))))
            null
        } ?: return
        assertColor(intArrayOf(255, 255, 0, 255), pixels[16, 16], message = "point")
        val row = (47..49).map { pixels[32, it] }
        assertTrue(row.any { it[1] == 255 && it[2] == 255 && it[0] == 0 }, "line: ${row.map { it.toList() }}")
    }

    @Test
    fun drawsInstancesWithTheirMatrices() {
        val pixels = render { scene, _ ->
            val mesh = InstancedMesh(PlaneGeometry(0.5, 0.5), MeshBasicMaterial(Color(1.0, 0.0, 1.0)), 2)
            mesh.setMatrixAt(0, Matrix4().makeTranslation(-0.5, 0.0, 0.0))
            mesh.setMatrixAt(1, Matrix4().makeTranslation(0.5, 0.0, 0.0))
            scene.add(mesh)
            null
        } ?: return
        assertColor(intArrayOf(255, 0, 255, 255), pixels[16, 32], message = "left instance")
        assertColor(intArrayOf(255, 0, 255, 255), pixels[48, 32], message = "right instance")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[32, 32], message = "between instances")
    }

    @Test
    fun depthTestKeepsTheNearestSurface() {
        val pixels = render { scene, _ ->
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(0.0, 0.0, 1.0))).apply { position.z = 1.0 })
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 0.0, 0.0))).apply { position.z = -1.0 })
            PerspectiveCamera(60.0, 1.0, 0.1, 100.0).apply { position.z = 3.0 }.let { null }
        } ?: return
        assertColor(intArrayOf(0, 0, 255, 255), pixels[32, 32])
    }

    @Test
    fun perspectiveViewWithFog() {
        val context = try { LwjglVulkanContext(size, size) } catch (error: Throwable) { return }
        try {
            val renderer = VulkanRenderer(context)
            val scene = Scene().apply { fog = Fog(Color(1.0, 1.0, 1.0), 1.0, 2.0) }
            scene.add(Mesh(PlaneGeometry(1.0, 1.0), MeshBasicMaterial(Color(0.0, 0.0, 0.0))).apply { position.z = -5.0 })
            val camera = PerspectiveCamera(60.0, 1.0, 0.1, 100.0)
            renderer.render(scene, camera)
            val pixels = ByteArray(size * size * 4)
            context.readPixels(0, 0, size, size, pixels)
            assertColor(intArrayOf(255, 255, 255, 255), Pixels(pixels, size)[32, 32], message = "fully fogged")
            assertColor(intArrayOf(0, 0, 0, 255), Pixels(pixels, size)[2, 2], message = "background")
            renderer.dispose()
        } finally {
            context.dispose()
        }
    }

    @Test
    fun viewportAndScissorUseTheLowerLeftOrigin() {
        val pixels = render { scene, renderer ->
            renderer.setClearColor(Color(0.0, 0.0, 1.0))
            renderer.setScissor(0, 0, 32, 32)
            renderer.setScissorTest(true)
            renderer.setViewport(0, 0, 32, 32)
            scene.add(Mesh(PlaneGeometry(2.0, 2.0), MeshBasicMaterial(Color(1.0, 1.0, 1.0))))
            null
        } ?: return
        assertColor(intArrayOf(255, 255, 255, 255), pixels[16, 48], message = "lower left")
        assertColor(intArrayOf(0, 0, 0, 0), pixels[48, 16], message = "outside the scissor, transparent black from the frame start")
        assertEquals(0, pixels[48, 48][2], "lower right stays outside")
    }

    /**
     * Lights a white floor at z = 0 through an occluder at z = 1 that covers the left half of the view. The
     * occluder writes neither color nor depth, so only its shadow is visible. With [lowerQuadrant], it covers
     * only the lower-left quadrant.
     */
    private fun renderShadowScene(
        light: Light,
        floorMaterial: Material = MeshLambertMaterial(Color(1.0, 1.0, 1.0)),
        lowerQuadrant: Boolean = false,
        configure: (VulkanRenderer, Mesh) -> Unit = { _, _ -> },
    ): Pixels? = render { scene, renderer ->
        renderer.shadowMap.enabled = true
        val floor = Mesh(PlaneGeometry(2.0, 2.0), floorMaterial).apply { receiveShadow = true }
        val occluder = Mesh(
            PlaneGeometry(1.0, if (lowerQuadrant) 1.0 else 2.0),
            MeshBasicMaterial().apply {
                side = Side.Double
                colorWrite = false
                depthWrite = false
            },
        ).apply {
            position.set(-0.5, if (lowerQuadrant) -0.5 else 0.0, 1.0)
            castShadow = true
        }
        light.castShadow = true
        scene.add(floor, occluder, light)
        configure(renderer, floor)
        null
    }

    @Test
    fun directionalLightsCastShadows() {
        val pixels = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }, lowerQuadrant = true) ?: return
        assertTrue(pixels[48, 48][0] > 100, "lit floor: ${pixels[48, 48].toList()}")
        assertTrue(pixels[16, 16][0] > 100, "lit upper left: ${pixels[16, 16].toList()}")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[16, 48], message = "shadowed lower left")
    }

    @Test
    fun shadowsFollowTheSettingsOfTheReceiverAndTheLight() {
        val lit = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }) { _, floor ->
            floor.receiveShadow = false
        } ?: return
        assertEquals(lit[48, 32].toList(), lit[16, 32].toList(), "a floor that receives no shadow")
        val disabled = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }) { renderer, _ ->
            renderer.shadowMap.enabled = false
        } ?: return
        assertEquals(disabled[48, 32].toList(), disabled[16, 32].toList(), "a disabled shadow map")
        val half = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0); shadow.intensity = 0.5 }) { renderer, _ ->
            renderer.shadowMap.type = ShadowMapType.Basic
        } ?: return
        val shadowed = half[16, 32][0]
        assertTrue(shadowed in 60..(half[48, 32][0] - 20), "half-intensity shadow: $shadowed of ${half[48, 32][0]}")
    }

    @Test
    fun spotLightsCastShadows() {
        val light = SpotLight(intensity = 30.0, angle = PI / 3).apply { position.set(0.0, 0.0, 3.0) }
        val pixels = renderShadowScene(light) { renderer, _ -> renderer.shadowMap.type = ShadowMapType.PCSS } ?: return
        assertTrue(pixels[48, 32][0] > 100, "lit floor: ${pixels[48, 32].toList()}")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[12, 32], message = "shadowed floor")
    }

    @Test
    fun pointLightsCastShadowsThroughTheirCubeViews() {
        val light = PointLight(intensity = 30.0).apply { position.set(0.0, 0.0, 2.0) }
        val pixels = renderShadowScene(light) ?: return
        assertTrue(pixels[48, 32][0] > 100, "lit floor: ${pixels[48, 32].toList()}")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[12, 32], message = "shadowed floor")
    }

    @Test
    fun shadowMaterialsShowOnlyTheShadow() {
        val pixels = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }, ShadowMaterial()) { renderer, _ ->
            renderer.setClearColor(Color(1.0, 1.0, 1.0))
        } ?: return
        assertColor(intArrayOf(255, 255, 255, 255), pixels[48, 32], message = "lit floor shows the background")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[16, 32], message = "shadow")
    }

    @Test
    fun varianceShadowsFilterTheDepthMoments() {
        val directional = DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }
        val pixels = renderShadowScene(directional, lowerQuadrant = true) { renderer, _ ->
            renderer.shadowMap.type = ShadowMapType.VSM
        } ?: return
        assertTrue(pixels[48, 48][0] > 100, "lit floor: ${pixels[48, 48].toList()}")
        assertTrue(pixels[16, 16][0] > 100, "lit upper left: ${pixels[16, 16].toList()}")
        assertColor(intArrayOf(0, 0, 0, 255), pixels[16, 48], message = "shadowed lower left")
        val reference = renderShadowScene(DirectionalLight().apply { position.set(0.0, 0.0, 5.0) }, lowerQuadrant = true) ?: return
        assertColor(reference[48, 48], pixels[48, 48], message = "the lit floor matches PCF")

        val spot = SpotLight(intensity = 30.0, angle = PI / 3).apply { position.set(0.0, 0.0, 3.0) }
        val spotPixels = renderShadowScene(spot) { renderer, _ -> renderer.shadowMap.type = ShadowMapType.VSM } ?: return
        assertTrue(spotPixels[48, 32][0] > 100, "lit floor under the spot light: ${spotPixels[48, 32].toList()}")
        assertColor(intArrayOf(0, 0, 0, 255), spotPixels[12, 32], message = "shadowed floor under the spot light")
    }

    @Test
    fun pointLightsCastNoVarianceShadows() {
        val light = PointLight(intensity = 30.0).apply { position.set(0.0, 0.0, 2.0) }
        val pixels = renderShadowScene(light) { renderer, _ -> renderer.shadowMap.type = ShadowMapType.VSM } ?: return
        assertColor(pixels[52, 32], pixels[12, 32], message = "mirrored points of the floor")
    }
}
