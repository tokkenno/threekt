package com.aitorgf.threekt.animation

import com.aitorgf.threekt.math.MathUtils
import com.aitorgf.threekt.math.Quaternion
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.SkinnedMesh
import kotlin.js.JsExport
import kotlin.math.PI
import kotlin.math.acos

/**
 * Rotates a skinned mesh's bone links so its effectors approach their targets, using cyclic coordinate descent.
 *
 * Threekt takes typed [CCDIKChain] instances. This port exposes iteration and Euler limits.
 * The upstream limitation axis, per-step angle range and blend controls are not exposed.
 */
@JsExport
class CCDIKSolver(private val mesh: SkinnedMesh, private val iks: Array<CCDIKChain>) {
    private val targetPosition = Vector3()
    private val linkPosition = Vector3()
    private val linkScale = Vector3()
    private val effectorVector = Vector3()
    private val targetVector = Vector3()
    private val axis = Vector3()
    private val inverseLink = Quaternion()
    private val rotation = Quaternion()

    /** Applies all chains in order, updating each rotated link and its descendants. */
    fun update(): CCDIKSolver {
        for (ik in iks) updateOne(ik)
        return this
    }

    /** Applies [ik] to the current world matrices. Update the containing scene before calling this method. */
    fun updateOne(ik: CCDIKChain): CCDIKSolver {
        val bones = checkNotNull(mesh.skeleton) { "CCDIKSolver: Mesh has no skeleton." }.bones
        val effector = bones[ik.effector]
        targetPosition.setFromMatrixPosition(bones[ik.target].matrixWorld)
        for (iteration in 0 until ik.iteration) {
            var rotated = false
            for (configuration in ik.links) {
                if (!configuration.enabled) break
                val link = bones[configuration.index]
                link.matrixWorld.decompose(linkPosition, inverseLink, linkScale)
                inverseLink.invert()
                effectorVector.setFromMatrixPosition(effector.matrixWorld).sub(linkPosition)
                    .applyQuaternion(inverseLink).normalize()
                targetVector.subVectors(targetPosition, linkPosition).applyQuaternion(inverseLink).normalize()
                val angle = acos(targetVector.dot(effectorVector).coerceIn(-1.0, 1.0))
                if (angle < 1e-5) continue
                axis.crossVectors(effectorVector, targetVector)
                if (axis.lengthSq() < 1e-12) continue
                link.quaternion.multiply(rotation.setFromAxisAngle(axis.normalize(), angle))
                val min = configuration.rotationMin
                val max = configuration.rotationMax
                if (min != null || max != null) {
                    val euler = link.rotation
                    euler.set(clampAngle(euler.x, min?.x, max?.x), clampAngle(euler.y, min?.y, max?.y),
                        clampAngle(euler.z, min?.z, max?.z))
                }
                link.updateMatrixWorld(true)
                rotated = true
            }
            if (!rotated) break
        }
        return this
    }

    private fun clampAngle(angle: Double, minimum: Double?, maximum: Double?): Double {
        val wrapped = if (minimum != null && maximum != null) {
            val center = (minimum + maximum) / 2
            center + MathUtils.euclideanModulo(angle - center + PI, 2 * PI) - PI
        } else angle
        return wrapped.coerceIn(minimum ?: Double.NEGATIVE_INFINITY, maximum ?: Double.POSITIVE_INFINITY)
    }
}
