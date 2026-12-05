package com.aitorgf.threekt.animation

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.MathUtils
import kotlin.js.JsExport

/**
 * A group of objects that receives a shared animation state.
 *
 * Usage:
 * - Add objects you would otherwise pass as root to the constructor or to [AnimationMixer.clipAction].
 * - Pass this group as the root instead.
 * - Objects can be added and removed while the mixer is running.
 *
 * The objects of a group appear as one object to the mixer, so the cache of the individual objects must be
 * controlled on the group. The animated properties must be compatible among all objects of the group, and a
 * property can be controlled either through a group or directly, but not both.
 *
 * Deviations from Three.js:
 * - [stats] returns a snapshot instead of an object with live getters.
 * - From JavaScript, the constructor takes no objects, and [add], [remove] and [uncache] take one object per
 *   call, because exported functions cannot take a variable number of arguments.
 */
@JsExport
class AnimationObjectGroup() {
    /** Creates a group with [objects] in use. */
    @JsExport.Ignore
    constructor(vararg objects: Object3D) : this() {
        add(*objects)
    }

    /** The number of objects of a group and how many of them are in use. */
    class Usage(
        /** The number of objects, cached or in use. */
        val total: Int,
        /** The number of objects in use. */
        val inUse: Int,
    )

    /** The memory usage of a group, returned by [stats]. */
    class Stats(
        /** The objects of the group. */
        val objects: Usage,
        /** The number of property bindings of each object. */
        val bindingsPerObject: Int,
    )

    /** The UUID of the group. */
    val uuid: String = MathUtils.generateUUID()

    // cached objects followed by the active ones
    private val objects = mutableListOf<Object3D>()

    /** The number of cached objects, which come first in the list of objects; read by [PropertyBinding.Composite]. */
    internal var nCachedObjects = 0 // threshold
        private set

    private val indicesByUUID = mutableMapOf<String, Int>() // for bookkeeping
    private val paths = mutableListOf<String>()
    private val parsedPaths = mutableListOf<PropertyBinding.ParsedPath>()
    private val bindings = mutableListOf<MutableList<PropertyBinding?>>()
    private val bindingsIndicesByPath = mutableMapOf<String, Int>() // inside: indices in these arrays

    /** Returns the numbers of objects and of bindings per object. */
    val stats: Stats get() = Stats(Usage(objects.size, objects.size - nCachedObjects), bindings.size)

    /** Adds [obj] to the group, or moves it back into use when it was removed. */
    fun add(obj: Object3D) = add(*arrayOf(obj))

    /** Adds [objects] to the group, or moves them back into use when they were removed. */
    @JsExport.Ignore
    fun add(vararg objects: Object3D) {
        val groupObjects = this.objects
        val indicesByUUID = indicesByUUID
        val paths = paths
        val parsedPaths = parsedPaths
        val bindings = bindings
        val nBindings = bindings.size
        var knownObject: Object3D? = null
        var nObjects = groupObjects.size
        var nCachedObjects = nCachedObjects
        for (obj in objects) {
            val uuid = obj.uuid
            val index = indicesByUUID[uuid]
            if (index == null) {
                // unknown object -> add it to the ACTIVE region
                indicesByUUID[uuid] = nObjects++
                groupObjects.add(obj)
                // accounting is done, now do the same for all bindings
                for (j in 0 until nBindings) bindings[j].add(PropertyBinding(obj, paths[j], parsedPaths[j]))
            } else if (index < nCachedObjects) {
                knownObject = groupObjects[index]
                // move existing object to the ACTIVE region
                val firstActiveIndex = --nCachedObjects
                val lastCachedObject = groupObjects[firstActiveIndex]
                indicesByUUID[lastCachedObject.uuid] = index
                groupObjects[index] = lastCachedObject
                indicesByUUID[uuid] = firstActiveIndex
                groupObjects[firstActiveIndex] = obj
                // accounting is done, now do the same for all bindings
                for (j in 0 until nBindings) {
                    val bindingsForPath = bindings[j]
                    val lastCached = bindingsForPath[firstActiveIndex]
                    // since we do not bother to create new bindings
                    // for objects that are cached, the binding may
                    // or may not exist
                    val binding = bindingsForPath[index] ?: PropertyBinding(obj, paths[j], parsedPaths[j])
                    bindingsForPath[index] = lastCached
                    bindingsForPath[firstActiveIndex] = binding
                }
            } else if (groupObjects[index] !== knownObject) {
                Logger.e(tag = "engine:animation/AnimationObjectGroup") {
                    "Different objects with the same UUID detected. Clean the caches or " +
                        "recreate your infrastructure when reloading scenes."
                }
            } // else the object is already where we want it to be
        }
        this.nCachedObjects = nCachedObjects
    }

    /** Removes [obj] from use. It stays cached until [uncache] is called. */
    fun remove(obj: Object3D) = remove(*arrayOf(obj))

    /** Removes [objects] from use. They stay cached until [uncache] is called. */
    @JsExport.Ignore
    fun remove(vararg objects: Object3D) {
        val groupObjects = this.objects
        val indicesByUUID = indicesByUUID
        val bindings = bindings
        var nCachedObjects = nCachedObjects
        for (obj in objects) {
            val uuid = obj.uuid
            val index = indicesByUUID[uuid]
            if (index != null && index >= nCachedObjects) {
                // move existing object into the CACHED region
                val lastCachedIndex = nCachedObjects++
                val firstActiveObject = groupObjects[lastCachedIndex]
                indicesByUUID[firstActiveObject.uuid] = index
                groupObjects[index] = firstActiveObject
                indicesByUUID[uuid] = lastCachedIndex
                groupObjects[lastCachedIndex] = obj
                // accounting is done, now do the same for all bindings
                for (bindingsForPath in bindings) {
                    val firstActive = bindingsForPath[lastCachedIndex]
                    val binding = bindingsForPath[index]
                    bindingsForPath[index] = firstActive
                    bindingsForPath[lastCachedIndex] = binding
                }
            }
        }
        this.nCachedObjects = nCachedObjects
    }

    /** Deallocates all memory resources for [obj]. */
    fun uncache(obj: Object3D) = uncache(*arrayOf(obj))

    /** Deallocates all memory resources for [objects]. */
    @JsExport.Ignore
    fun uncache(vararg objects: Object3D) {
        val groupObjects = this.objects
        val indicesByUUID = indicesByUUID
        val bindings = bindings
        var nCachedObjects = nCachedObjects
        var nObjects = groupObjects.size
        for (obj in objects) {
            val uuid = obj.uuid
            val index = indicesByUUID[uuid] ?: continue
            indicesByUUID.remove(uuid)
            if (index < nCachedObjects) {
                // object is cached, shrink the CACHED region
                val firstActiveIndex = --nCachedObjects
                val lastCachedObject = groupObjects[firstActiveIndex]
                val lastIndex = --nObjects
                val lastObject = groupObjects[lastIndex]
                if (index != firstActiveIndex) {
                    // last cached object takes this object's place
                    indicesByUUID[lastCachedObject.uuid] = index
                }
                groupObjects[index] = lastCachedObject
                if (firstActiveIndex != lastIndex) {
                    // last object goes to the activated slot and pop
                    indicesByUUID[lastObject.uuid] = firstActiveIndex
                }
                groupObjects[firstActiveIndex] = lastObject
                groupObjects.removeAt(groupObjects.size - 1)
                // accounting is done, now do the same for all bindings
                for (bindingsForPath in bindings) {
                    val lastCached = bindingsForPath[firstActiveIndex]
                    val last = bindingsForPath[lastIndex]
                    bindingsForPath[index] = lastCached
                    bindingsForPath[firstActiveIndex] = last
                    bindingsForPath.removeAt(bindingsForPath.size - 1)
                }
            } else {
                // object is active, just swap with the last and pop
                val lastIndex = --nObjects
                val lastObject = groupObjects[lastIndex]
                if (index != lastIndex) indicesByUUID[lastObject.uuid] = index
                groupObjects[index] = lastObject
                groupObjects.removeAt(groupObjects.size - 1)
                // accounting is done, now do the same for all bindings
                for (bindingsForPath in bindings) {
                    bindingsForPath[index] = bindingsForPath[lastIndex]
                    bindingsForPath.removeAt(bindingsForPath.size - 1)
                }
            }
        }
        this.nCachedObjects = nCachedObjects
    }

    // Internal interface used by befriended PropertyBinding.Composite:

    /**
     * Returns the bindings of [path] for the objects of the group, one per object, which the group keeps up to
     * date as objects are added and removed. Cached objects have no binding.
     */
    internal fun subscribe(path: String, parsedPath: PropertyBinding.ParsedPath): MutableList<PropertyBinding?> {
        bindingsIndicesByPath[path]?.let { return bindings[it] }
        val objects = objects
        val bindingsForPath = MutableList<PropertyBinding?>(objects.size) { null }
        bindingsIndicesByPath[path] = bindings.size
        paths.add(path)
        parsedPaths.add(parsedPath)
        bindings.add(bindingsForPath)
        for (i in nCachedObjects until objects.size) bindingsForPath[i] = PropertyBinding(objects[i], path, parsedPath)
        return bindingsForPath
    }

    /** Stops updating the bindings of [path] returned by [subscribe]. */
    internal fun unsubscribe(path: String) {
        val index = bindingsIndicesByPath[path] ?: return
        val lastBindingsIndex = bindings.size - 1
        val lastBindingsPath = paths[lastBindingsIndex]
        bindingsIndicesByPath[lastBindingsPath] = index
        bindingsIndicesByPath.remove(path)
        bindings[index] = bindings[lastBindingsIndex]
        bindings.removeAt(lastBindingsIndex)
        parsedPaths[index] = parsedPaths[lastBindingsIndex]
        parsedPaths.removeAt(lastBindingsIndex)
        paths[index] = paths[lastBindingsIndex]
        paths.removeAt(lastBindingsIndex)
    }
}
