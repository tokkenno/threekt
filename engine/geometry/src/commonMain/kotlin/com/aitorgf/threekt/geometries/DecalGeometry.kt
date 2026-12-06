package com.aitorgf.threekt.geometries

import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.core.Float32BufferAttribute
import com.aitorgf.threekt.math.Euler
import com.aitorgf.threekt.math.Matrix3
import com.aitorgf.threekt.math.Matrix4
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.objects.Mesh
import kotlin.js.JsExport
import kotlin.math.abs

/**
 * Creates a decal mesh that serves different kinds of purposes, for example adding unique details to models,
 * performing dynamic visual environmental changes or covering seams.
 *
 * The faces of [mesh] are transformed into the space of a box-shaped projector at [position] with [orientation]
 * and [size], clipped against the six faces of that box, and transformed back to world space. Texture coordinates
 * are the projector-space `x`/`y` mapped to `[0, 1]` over [size]. The geometry has `position` and `uv` attributes,
 * and a `normal` attribute when [mesh] has normals. Positions are in world space, so add the decal to the scene
 * or attach it to [mesh] (as `Object3D.attach()` keeps its world transform).
 *
 * Decal projections can be distorted around corners, see
 * [Decal projections without distortions](https://github.com/mrdoob/three.js/issues/21187).
 * Reference: [How to project decals](http://blog.wolfire.com/2009/06/how-to-project-decals/).
 *
 * The world matrix of [mesh] is read as is: call `updateMatrixWorld()` first if its transform changed.
 * Like the other addon geometries, it serializes as a plain buffer geometry with its generated attributes.
 *
 * @param mesh The base mesh the decal is projected on.
 * @param position The position of the decal projector.
 * @param orientation The orientation of the decal projector.
 * @param size The scale of the decal projector.
 */
@JsExport
class DecalGeometry(
    mesh: Mesh = Mesh(),
    position: Vector3 = Vector3(),
    orientation: Euler = Euler(),
    size: Vector3 = Vector3(1.0, 1.0, 1.0),
) : BufferGeometry() {
    init {
        // buffers

        val vertices = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val uvs = ArrayList<Float>()

        // helpers

        val plane = Vector3()

        val normalMatrix = Matrix3().getNormalMatrix(mesh.matrixWorld)

        // this matrix represents the transformation of the decal projector

        val projectorMatrix = Matrix4()
        projectorMatrix.makeRotationFromEuler(orientation)
        projectorMatrix.setPosition(position)

        val projectorMatrixInverse = Matrix4()
        projectorMatrixInverse.copy(projectorMatrix).invert()

        fun pushDecalVertex(decalVertices: MutableList<DecalVertex>, vertex: Vector3, normal: Vector3?) {
            // transform the vertex to world space, then to projector space

            vertex.applyMatrix4(mesh.matrixWorld)
            vertex.applyMatrix4(projectorMatrixInverse)

            if (normal != null) {
                normal.applyNormalMatrix(normalMatrix)
                decalVertices.add(DecalVertex(vertex.copy(), normal.copy()))
            } else {
                decalVertices.add(DecalVertex(vertex.copy()))
            }
        }

        fun clip(v0: DecalVertex, v1: DecalVertex, p: Vector3, s: Double): DecalVertex {
            val d0 = v0.position.dot(p) - s
            val d1 = v1.position.dot(p) - s

            val s0 = d0 / (d0 - d1)

            val position = Vector3(
                v0.position.x + s0 * (v1.position.x - v0.position.x),
                v0.position.y + s0 * (v1.position.y - v0.position.y),
                v0.position.z + s0 * (v1.position.z - v0.position.z),
            )

            val n0 = v0.normal
            val n1 = v1.normal
            val normal = if (n0 != null && n1 != null) {
                Vector3(
                    n0.x + s0 * (n1.x - n0.x),
                    n0.y + s0 * (n1.y - n0.y),
                    n0.z + s0 * (n1.z - n0.z),
                )
            } else {
                null
            }

            // need to clip more values (texture coordinates)? do it this way:
            // intersectpoint.value = a.value + s * ( b.value - a.value );

            return DecalVertex(position, normal)
        }

        fun clipGeometry(inVertices: List<DecalVertex>, plane: Vector3): MutableList<DecalVertex> {
            val outVertices = ArrayList<DecalVertex>()

            val s = 0.5 * abs(size.dot(plane))

            // a single iteration clips one face,
            // which consists of three consecutive 'DecalVertex' objects

            for (i in 0 until inVertices.size - 2 step 3) {
                val d1 = inVertices[i].position.dot(plane) - s
                val d2 = inVertices[i + 1].position.dot(plane) - s
                val d3 = inVertices[i + 2].position.dot(plane) - s

                val v1Out = d1 > 0
                val v2Out = d2 > 0
                val v3Out = d3 > 0

                // calculate, how many vertices of the face lie outside of the clipping plane

                val total = (if (v1Out) 1 else 0) + (if (v2Out) 1 else 0) + (if (v3Out) 1 else 0)

                when (total) {
                    0 -> {
                        // the entire face lies inside of the plane, no clipping needed

                        outVertices.add(inVertices[i])
                        outVertices.add(inVertices[i + 1])
                        outVertices.add(inVertices[i + 2])
                    }

                    1 -> {
                        // one vertex lies outside of the plane, perform clipping

                        if (v2Out) {
                            val nV1 = inVertices[i]
                            val nV2 = inVertices[i + 2]
                            val nV3 = clip(inVertices[i + 1], nV1, plane, s)
                            val nV4 = clip(inVertices[i + 1], nV2, plane, s)

                            outVertices.add(nV3)
                            outVertices.add(nV2.clone())
                            outVertices.add(nV1.clone())

                            outVertices.add(nV2.clone())
                            outVertices.add(nV3.clone())
                            outVertices.add(nV4)
                        } else {
                            // v1Out or v3Out: the inside edge keeps its winding
                            val outside = if (v1Out) inVertices[i] else inVertices[i + 2]
                            val nV1 = if (v1Out) inVertices[i + 1] else inVertices[i]
                            val nV2 = if (v1Out) inVertices[i + 2] else inVertices[i + 1]
                            val nV3 = clip(outside, nV1, plane, s)
                            val nV4 = clip(outside, nV2, plane, s)

                            outVertices.add(nV1.clone())
                            outVertices.add(nV2.clone())
                            outVertices.add(nV3)

                            outVertices.add(nV4)
                            outVertices.add(nV3.clone())
                            outVertices.add(nV2.clone())
                        }
                    }

                    2 -> {
                        // two vertices lies outside of the plane, perform clipping

                        val (inside, first, second) = when {
                            !v1Out -> Triple(i, i + 1, i + 2)
                            !v2Out -> Triple(i + 1, i + 2, i)
                            else -> Triple(i + 2, i, i + 1)
                        }
                        val nV1 = inVertices[inside].clone()
                        val nV2 = clip(nV1, inVertices[first], plane, s)
                        val nV3 = clip(nV1, inVertices[second], plane, s)
                        outVertices.add(nV1)
                        outVertices.add(nV2)
                        outVertices.add(nV3)
                    }

                    // 3: the entire face lies outside of the plane, so let's discard the corresponding vertices
                }
            }

            return outVertices
        }

        fun generate() {
            var decalVertices: MutableList<DecalVertex> = ArrayList()

            // handle different geometry types

            val geometry = mesh.geometry

            val positionAttribute = geometry.getAttribute("position") ?: return // empty geometry
            val normalAttribute = geometry.getAttribute("normal")

            fun read(attribute: BufferAttribute, index: Int) =
                Vector3(attribute.getX(index), attribute.getY(index), attribute.getZ(index))

            // first, create an array of 'DecalVertex' objects
            // three consecutive 'DecalVertex' objects represent a single face
            //
            // this data structure will be later used to perform the clipping

            val index = geometry.index
            val count = index?.count ?: positionAttribute.count
            for (i in 0 until count) {
                // indexed or non-indexed BufferGeometry
                val vertexIndex = index?.getX(i)?.toInt() ?: i
                pushDecalVertex(decalVertices, read(positionAttribute, vertexIndex), normalAttribute?.let { read(it, vertexIndex) })
            }

            // second, clip the geometry so that it doesn't extend out from the projector

            decalVertices = clipGeometry(decalVertices, plane.set(1.0, 0.0, 0.0))
            decalVertices = clipGeometry(decalVertices, plane.set(-1.0, 0.0, 0.0))
            decalVertices = clipGeometry(decalVertices, plane.set(0.0, 1.0, 0.0))
            decalVertices = clipGeometry(decalVertices, plane.set(0.0, -1.0, 0.0))
            decalVertices = clipGeometry(decalVertices, plane.set(0.0, 0.0, 1.0))
            decalVertices = clipGeometry(decalVertices, plane.set(0.0, 0.0, -1.0))

            // third, generate final vertices, normals and uvs

            for (decalVertex in decalVertices) {
                // create texture coordinates (we are still in projector space)

                uvs.add((0.5 + decalVertex.position.x / size.x).toFloat())
                uvs.add((0.5 + decalVertex.position.y / size.y).toFloat())

                // transform the vertex back to world space

                decalVertex.position.applyMatrix4(projectorMatrix)

                // now create vertex and normal buffer data

                vertices.add(decalVertex.position.x.toFloat())
                vertices.add(decalVertex.position.y.toFloat())
                vertices.add(decalVertex.position.z.toFloat())

                decalVertex.normal?.let { normals.add(it.x.toFloat()); normals.add(it.y.toFloat()); normals.add(it.z.toFloat()) }
            }
        }

        // generate buffers

        generate()

        // build geometry

        setAttribute("position", Float32BufferAttribute(vertices.toFloatArray(), 3))
        setAttribute("uv", Float32BufferAttribute(uvs.toFloatArray(), 2))

        if (normals.isNotEmpty()) {
            setAttribute("normal", Float32BufferAttribute(normals.toFloatArray(), 3))
        }
    }
}
