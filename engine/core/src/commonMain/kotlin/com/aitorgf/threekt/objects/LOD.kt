package com.aitorgf.threekt.objects

import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.core.Intersection
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.core.Raycaster
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport
import kotlin.math.abs

/**
 * A level of detail object: shows one of several versions of an object, with more or fewer triangles,
 * depending on its distance to the camera.
 *
 * ```kotlin
 * val lod = LOD()
 * for (i in 0 until 3) {
 *     val geometry = IcosahedronGeometry(10.0, 3 - i)
 *     lod.addLevel(Mesh(geometry, material), i * 75.0)
 * }
 * scene.add(lod)
 * ```
 *
 * Threekt deviations:
 * - [levels] returns a copy of the levels, which Three.js exposes as a read-only property holding a mutable
 *   array: add and remove levels with [addLevel] and [removeLevel]. The [Level]s themselves can be changed.
 * - Levels are serialized with the UUIDs of their objects, which are children of the LOD, and restored from
 *   them by [deserialize], as `ObjectLoader` does.
 */
@JsExport
class LOD : Object3D() {
    /**
     * A level of an [LOD].
     *
     * @param object The object displayed at this level.
     * @param distance The distance at which to display this level of detail.
     * @param hysteresis The threshold, as a fraction of [distance], used to avoid flickering at the boundary.
     */
    class Level(val `object`: Object3D, var distance: Double, var hysteresis: Double)

    private val levelList = mutableListOf<Level>()

    /** The levels of detail, sorted by [Level.distance]. The array is a copy. */
    val levels: Array<Level> get() = levelList.toTypedArray()

    private var currentLevel = 0

    /**
     * Whether the renderer calls [update] in each frame. Set it to false to choose the level yourself by
     * calling [update].
     */
    var autoUpdate = true

    /**
     * Copies [source] without its children and, when it is an LOD, clones the objects of its levels and copies
     * [autoUpdate]. Returns this LOD.
     */
    override fun copy(source: Object3D, recursive: Boolean): LOD {
        super.copy(source, false)
        if (source is LOD) {
            for (level in source.levelList) {
                addLevel(level.`object`.clone(), level.distance, level.hysteresis)
            }
            autoUpdate = source.autoUpdate
        }
        return this
    }

    override fun clone(recursive: Boolean): LOD = LOD().copy(this, recursive)

    /**
     * Adds [object] as a level displayed from [distance], whose sign is ignored, and as a child of this LOD.
     * [hysteresis] is the fraction of [distance] that the camera must move past the boundary before the level
     * changes. Returns this LOD.
     */
    fun addLevel(`object`: Object3D, distance: Double = 0.0, hysteresis: Double = 0.0): LOD {
        val levelDistance = abs(distance)
        var l = 0
        while (l < levelList.size) {
            if (levelDistance < levelList[l].distance) break
            l++
        }
        levelList.add(l, Level(`object`, levelDistance, hysteresis))
        add(`object`)
        return this
    }

    /**
     * Removes the first level whose distance is [distance] and its object from the children. Returns whether a
     * level was removed.
     */
    fun removeLevel(distance: Double): Boolean {
        for (i in levelList.indices) {
            if (levelList[i].distance == distance) {
                val removed = levelList.removeAt(i)
                remove(removed.`object`)
                return true
            }
        }
        return false
    }

    /** Returns the index of the level chosen by the last [update]. */
    fun getCurrentLevel(): Int = currentLevel

    /** Returns the object of the level for [distance], or null when there are no levels. */
    fun getObjectForDistance(distance: Double): Object3D? {
        val levels = levelList
        if (levels.isEmpty()) return null
        var i = 1
        while (i < levels.size) {
            var levelDistance = levels[i].distance
            if (levels[i].`object`.visible) {
                levelDistance -= levelDistance * levels[i].hysteresis
            }
            if (distance < levelDistance) break
            i++
        }
        return levels[i - 1].`object`
    }

    /** Raycasts the object of the level for the distance from the ray origin to this LOD. */
    override fun raycast(raycaster: Raycaster, intersects: MutableList<Intersection>): Boolean {
        if (levelList.isNotEmpty()) {
            v1.setFromMatrixPosition(matrixWorld)
            val distance = raycaster.ray.origin.distanceTo(v1)
            getObjectForDistance(distance)!!.raycast(raycaster, intersects)
        }
        return true
    }

    /**
     * Shows the object of the level for the distance from [camera] to this LOD, divided by the zoom of the
     * camera, and hides the others. World matrices must be current.
     */
    fun update(camera: Camera) {
        val levels = levelList
        if (levels.size > 1) {
            v1.setFromMatrixPosition(camera.matrixWorld)
            v2.setFromMatrixPosition(matrixWorld)
            val distance = v1.distanceTo(v2) / camera.zoom
            levels[0].`object`.visible = true
            var i = 1
            while (i < levels.size) {
                var levelDistance = levels[i].distance
                if (levels[i].`object`.visible) {
                    levelDistance -= levelDistance * levels[i].hysteresis
                }
                if (distance >= levelDistance) {
                    levels[i - 1].`object`.visible = false
                    levels[i].`object`.visible = true
                } else {
                    break
                }
                i++
            }
            currentLevel = i - 1
            while (i < levels.size) {
                levels[i].`object`.visible = false
                i++
            }
        }
    }

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("autoUpdate", autoUpdate),
        ValueNode("levelObjects", Array(levelList.size) { levelList[it].`object`.uuid }),
        ValueNode("levelDistances", DoubleArray(levelList.size) { levelList[it].distance }),
        ValueNode("levelHysteresis", DoubleArray(levelList.size) { levelList[it].hysteresis }),
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        autoUpdate = o.read("autoUpdate", autoUpdate)
        val uuids = o.strings("levelObjects") ?: emptyArray()
        val distances = o.doubles("levelDistances") ?: DoubleArray(0)
        val hysteresis = o.doubles("levelHysteresis") ?: DoubleArray(0)
        levelList.clear()
        for (i in uuids.indices) {
            val child = children.firstOrNull { it.uuid == uuids[i] } ?: continue
            levelList.add(Level(child, distances.getOrElse(i) { 0.0 }, hysteresis.getOrElse(i) { 0.0 }))
        }
    }

    private companion object {
        val v1 = Vector3()
        val v2 = Vector3()
    }
}
