package com.aitorgf.threekt.helpers

import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.materials.LineBasicMaterial
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.LineSegments
import kotlin.js.JsExport

/**
 * Draws the bones of a skeleton as line segments, one from each bone whose parent is a bone to that parent.
 * Each segment blends from the first color at the bone to the second at its parent, blue to green by default.
 *
 * The segments are measured in the space of [root] whenever the scene updates world matrices, and the helper
 * takes the world transform of [root], so add it to the scene root or to an untransformed parent. Add it after
 * [root] so that the bones' world matrices are current when the helper reads them. The material ignores depth,
 * so the skeleton stays visible inside a mesh.
 *
 * Deviations from Three.js: `isSkeletonHelper` is replaced by Kotlin's `is SkeletonHelper` check. Upstream
 * shares `root.matrixWorld` as the helper's `matrix`; Threekt's `matrix` is not replaceable, so
 * [updateMatrixWorld] copies the root's world matrix into it instead.
 *
 * @param obj Usually a `SkinnedMesh`, but any object whose descendants include a hierarchy of [Bone]s works.
 */
@JsExport
class SkeletonHelper(obj: Object3D) : LineSegments(BufferGeometry(), createMaterial()) {
    /** The object being visualized. */
    val root: Object3D = obj

    /** The bones that the helper visualizes: [root] if it is a bone and its bone descendants, depth first. */
    val bones: Array<Bone> = getBoneList(obj).toTypedArray()

    init {
        setVertexAttributes(geometry, bones)

        matrixAutoUpdate = false

        // colors
        val color1 = Color(0x0000ff)
        val color2 = Color(0x00ff00)

        setColors(color1, color2)
    }

    /** Moves the segment end points to the current bone positions, then updates this helper's world matrix. */
    override fun updateMatrixWorld(force: Boolean) {
        val position = geometry.getAttribute("position") as Float32BufferAttribute

        matrixWorldInv.copy(root.matrixWorld).invert()

        var j = 0
        for (bone in bones) {
            val parent = bone.parent
            if (parent is Bone) {
                boneMatrix.multiplyMatrices(matrixWorldInv, bone.matrixWorld)
                vector.setFromMatrixPosition(boneMatrix)
                position.setXYZ(j, vector.x, vector.y, vector.z)

                boneMatrix.multiplyMatrices(matrixWorldInv, parent.matrixWorld)
                vector.setFromMatrixPosition(boneMatrix)
                position.setXYZ(j + 1, vector.x, vector.y, vector.z)

                j += 2
            }
        }

        position.markUpdated()

        // stands in for upstream's `this.matrix = object.matrixWorld`
        matrix.copy(root.matrixWorld)

        super.updateMatrixWorld(force)
    }

    /**
     * Sets the color of each segment at its bone to [color1] and at its parent to [color2]. Returns this
     * helper.
     */
    fun setColors(color1: Color, color2: Color): SkeletonHelper {
        val colorAttribute = geometry.getAttribute("color") as Float32BufferAttribute

        for (i in 0 until colorAttribute.count step 2) {
            colorAttribute.setXYZ(i, color1.r, color1.g, color1.b)
            colorAttribute.setXYZ(i + 1, color2.r, color2.g, color2.b)
        }

        colorAttribute.markUpdated()

        return this
    }

    /** Disposes this helper, its geometry and its material. Call it when the helper is no longer used. */
    override fun dispose() {
        super.dispose()

        geometry.dispose()
        material.dispose()
    }

    private companion object {
        private val vector = Vector3()
        private val boneMatrix = Matrix4()
        private val matrixWorldInv = Matrix4()

        fun getBoneList(obj: Object3D): List<Bone> {
            val boneList = mutableListOf<Bone>()
            if (obj is Bone) boneList.add(obj)
            for (child in obj.children) boneList.addAll(getBoneList(child))
            return boneList
        }

        /**
         * Gives [geometry] two vertices per bone with a bone parent, positioned by [updateMatrixWorld] and colored
         * by [setColors]. Runs after construction so that the bone list is collected only once.
         */
        fun setVertexAttributes(geometry: BufferGeometry, bones: Array<Bone>) {
            val count = bones.count { it.parent is Bone } * 2
            geometry
                .setAttribute("position", Float32BufferAttribute(FloatArray(count * 3), 3))
                .setAttribute("color", Float32BufferAttribute(FloatArray(count * 3), 3))
        }

        fun createMaterial() = LineBasicMaterial().apply {
            vertexColors = true
            depthTest = false
            depthWrite = false
            toneMapped = false
            transparent = true
        }
    }
}
