package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.Line
import com.aitorgf.threekt.objects.Mesh
import com.aitorgf.threekt.objects.Points
import com.aitorgf.threekt.objects.Sprite

/*
 * Members of the math module's `Frustum` that test scene objects. Three.js defines them as methods of
 * `Frustum`; Threekt adds them as extension functions because the math module has no dependencies. `Frustum` is not
 * exported to JavaScript, so neither are these extensions, and there is no `CoreFrustum` holder class.
 */

/** Scratch sphere shared by the tests below, as the module-level `_sphere` of Three.js. */
private val frustumSphere = Sphere()

private val defaultSpriteCenter = Vector2(0.5, 0.5)

/**
 * Tests whether the world-space bounding sphere of [object3D] intersects this frustum, using its current
 * world transform. Instanced meshes use their own bounding sphere, which covers every instance; meshes,
 * lines and points use the bounding sphere of their geometry. Missing spheres are computed first.
 * Returns false for other objects, which Three.js cannot test either.
 */
fun Frustum.intersectsObject(object3D: Object3D): Boolean {
    if (object3D is InstancedMesh) {
        if (object3D.boundingSphere == null) object3D.computeBoundingSphere()
        frustumSphere.copy(object3D.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
    } else {
        val geometry = when (object3D) {
            is Mesh -> object3D.geometry
            is Line -> object3D.geometry
            is Points -> object3D.geometry
            is Sprite -> object3D.geometry
            else -> return false
        }
        if (geometry.boundingSphere == null) geometry.computeBoundingSphere()
        frustumSphere.copy(geometry.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
    }
    return intersectsSphere(frustumSphere)
}

/**
 * Tests the bounding sphere of [sprite] using its current world transform. The sphere grows with the
 * distance of the sprite's center from the middle of the quad.
 */
fun Frustum.intersectsSprite(sprite: Sprite): Boolean {
    frustumSphere.center.set(0.0, 0.0, 0.0)
    val offset = defaultSpriteCenter.distanceTo(sprite.center)
    frustumSphere.radius = 0.7071067811865476 + offset
    frustumSphere.applyMatrix4(sprite.matrixWorld)
    return intersectsSphere(frustumSphere)
}
