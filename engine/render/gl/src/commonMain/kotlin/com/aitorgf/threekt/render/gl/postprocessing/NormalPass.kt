package com.aitorgf.threekt.render.gl.postprocessing

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.materials.Blending
import com.aitorgf.threekt.materials.MeshNormalMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.objects.Line
import com.aitorgf.threekt.objects.Points
import com.aitorgf.threekt.objects.Sprite
import com.aitorgf.threekt.render.gl.WebGLRenderer
import com.aitorgf.threekt.scenes.Scene

/** Renders view-space normals into the current target while excluding non-mesh primitives. */
internal class NormalPass(private val scene: Scene, private val camera: Camera) {
    private val material = MeshNormalMaterial().apply { blending = Blending.None }
    private val hidden = mutableListOf<Object3D>()
    private val clearColor = Color(0.5, 0.5, 1.0)

    fun render(renderer: WebGLRenderer) {
        val background = scene.background
        val overrideMaterial = scene.overrideMaterial
        scene.traverse { object3D ->
            if (object3D.visible && (object3D is Line || object3D is Points || object3D is Sprite)) {
                hidden.add(object3D)
                object3D.visible = false
            }
        }
        scene.background = clearColor
        scene.overrideMaterial = material
        try {
            renderer.render(scene, camera)
        } finally {
            scene.overrideMaterial = overrideMaterial
            scene.background = background
            for (object3D in hidden) object3D.visible = true
            hidden.clear()
        }
    }

    fun dispose() = material.dispose()
}
