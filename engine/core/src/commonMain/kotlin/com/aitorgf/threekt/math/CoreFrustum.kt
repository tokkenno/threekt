package com.aitorgf.threekt.math

import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.*

/**
 * Members of the math module's `Frustum` that test scene objects. Three.js defines them as methods of
 * `Frustum`; the math module has no dependencies, so the core provides them as static methods that take the
 * frustum first: `CoreFrustum.intersectsObject(frustum, object)`. `Frustum` is not exported to JavaScript, so
 * neither is this class.
 */
class CoreFrustum private constructor() {
    companion object {
        /** Scratch sphere shared by the tests below, as the module-level `_sphere` of Three.js. */
        private val sphere = Sphere()

        private val defaultSpriteCenter = Vector2(0.5, 0.5)

        /**
         * Tests whether the world-space bounding sphere of [object3D] intersects [frustum], using its current
         * world transform. Instanced and batched meshes use their own bounding sphere, which covers every
         * instance, and skinned meshes theirs, in the current pose; meshes, lines and points use the bounding
         * sphere of their geometry. Missing spheres are computed first.
         * Returns false for other objects, which Three.js cannot test either.
         */
        fun intersectsObject(frustum: Frustum, object3D: Object3D): Boolean {
            when (object3D) {
                is InstancedMesh -> {
                    if (object3D.boundingSphere == null) object3D.computeBoundingSphere()
                    sphere.copy(object3D.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
                }

                is SkinnedMesh -> {
                    if (object3D.boundingSphere == null) object3D.computeBoundingSphere()
                    sphere.copy(object3D.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
                }

                is BatchedMesh -> {
                    if (object3D.boundingSphere == null) object3D.computeBoundingSphere()
                    sphere.copy(object3D.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
                }

                else -> {
                    val geometry = when (object3D) {
                        is Mesh -> object3D.geometry
                        is Line -> object3D.geometry
                        is Points -> object3D.geometry
                        is Sprite -> object3D.geometry
                        else -> return false
                    }
                    if (geometry.boundingSphere == null) geometry.computeBoundingSphere()
                    sphere.copy(geometry.boundingSphere!!).applyMatrix4(object3D.matrixWorld)
                }
            }
            return frustum.intersectsSphere(sphere)
        }

        /**
         * Tests the bounding sphere of [sprite] against [frustum] using its current world transform. The sphere
         * grows with the distance of the sprite's center from the middle of the quad.
         */
        fun intersectsSprite(frustum: Frustum, sprite: Sprite): Boolean {
            sphere.center.set(0.0, 0.0, 0.0)
            val offset = defaultSpriteCenter.distanceTo(sprite.center)
            sphere.radius = 0.7071067811865476 + offset
            sphere.applyMatrix4(sprite.matrixWorld)
            return frustum.intersectsSphere(sphere)
        }
    }
}
