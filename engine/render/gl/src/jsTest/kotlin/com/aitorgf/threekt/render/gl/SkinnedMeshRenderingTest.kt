package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.geometries.PlaneGeometry
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.Skeleton
import com.aitorgf.threekt.objects.SkinnedMesh
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import com.aitorgf.threekt.scenes.Scene
import kotlin.test.Test
import kotlin.test.assertEquals

class SkinnedMeshRenderingTest {
    @Test
    fun boneTextureMovesVerticesAndUpdatesAfterEachRender() {
        val context = WebGL2Context(js("document.createElement('canvas')"))
        val renderer = WebGLRenderer(context)
        val target = WebGLRenderTarget(16, 16, RenderTargetType.Float)
        val camera = OrthographicCamera(-1.0, 1.0, 1.0, -1.0, 0.1, 5.0).apply { position.z = 2.0 }
        val geometry = PlaneGeometry(0.5, 0.5)
        val count = geometry.getAttribute("position")!!.count
        geometry.setAttribute("skinIndex", Float32BufferAttribute(FloatArray(count * 4), 4))
        geometry.setAttribute("skinWeight", Float32BufferAttribute(FloatArray(count * 4) { if (it % 4 == 0) 1f else 0f }, 4))
        val bone = Bone()
        val mesh = SkinnedMesh(geometry, MeshBasicMaterial(Color(1.0, 0.0, 0.0)))
        mesh.add(bone)
        mesh.bind(Skeleton(arrayOf(bone)))
        mesh.frustumCulled = false
        val scene = Scene().apply { add(mesh) }
        val pixel = FloatArray(4)
        try {
            renderer.setRenderTarget(target)
            renderer.render(scene, camera)
            renderer.readRenderTargetPixels(target, 8, 8, 1, 1, pixel)
            assertEquals(1f, pixel[0])
            bone.position.x = 0.65
            renderer.render(scene, camera)
            renderer.readRenderTargetPixels(target, 8, 8, 1, 1, pixel)
            assertEquals(0f, pixel[0])
            renderer.readRenderTargetPixels(target, 13, 8, 1, 1, pixel)
            assertEquals(1f, pixel[0])
            assertEquals(0, context.getError())
        } finally {
            mesh.skeleton?.dispose()
            target.dispose()
            renderer.dispose()
        }
    }
}
