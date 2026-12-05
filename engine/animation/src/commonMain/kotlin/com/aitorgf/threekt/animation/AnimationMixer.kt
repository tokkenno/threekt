package com.aitorgf.threekt.animation

import com.aitorgf.threekt.core.EventDispatcher
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.math.Interpolant
import com.aitorgf.threekt.math.interpolants.LinearInterpolant
import kotlin.js.JsExport
import kotlin.js.JsName
import kotlin.math.sign

/**
 * A player for animations on a particular object in the scene. When multiple objects are animated
 * independently, use one mixer per object.
 *
 * Dispatches an [AnimationActionEvent] of type `finished` when an action finishes and of type `loop` when
 * it starts a new loop.
 *
 * Deviations from Three.js:
 * - The root is an `Object3D` or an [AnimationObjectGroup], typed as [Any] because the core cannot refer to
 *   the group. Other roots are rejected.
 * - [clipAction], [existingAction] and [uncacheAction] have separate overloads for a clip and for a clip
 *   name, which JavaScript calls as `clipActionByName()`, `existingActionByName()` and
 *   `uncacheActionByName()`. Names are searched in the animations of the root, which an
 *   [AnimationObjectGroup] does not have.
 * - The mixer caches a binding with the root and track name it was created for, which Three.js reads from
 *   the binding, so that bindings of an [AnimationObjectGroup] can also be uncached, and forgets the cache
 *   position of an uncached binding and action, so that playing an action again after [uncacheClip] caches it again.
 *
 * @param root The object whose animations this mixer plays.
 * @throws IllegalArgumentException if [root] is neither an `Object3D` nor an [AnimationObjectGroup].
 */
@JsExport
class AnimationMixer(private val root: Any) : EventDispatcher() {
    /** The numbers of cached objects of a kind and how many of them are in use. */
    class Usage(
        /** The number of cached objects. */
        val total: Int,
        /** The number of cached objects in use. */
        val inUse: Int,
    )

    /** The memory usage of a mixer, returned by [stats]. */
    class Stats(
        /** The actions, which are in use while they are scheduled. */
        val actions: Usage,
        /** The property mixers, which are in use while an action that uses them is scheduled. */
        val bindings: Usage,
        /** The interpolants used for fading and warping. */
        val controlInterpolants: Usage,
    )

    private class ActionsForClip(val knownActions: MutableList<AnimationAction>) {
        val actionByRoot = mutableMapOf<String, AnimationAction>()
    }

    private val actions = mutableListOf<AnimationAction>() // 'nActiveActions' followed by inactive ones
    private var nActiveActions = 0
    private val actionsByClip = mutableMapOf<String, ActionsForClip>()
    private val bindings = mutableListOf<PropertyMixer>() // 'nActiveBindings' followed by inactive ones
    private var nActiveBindings = 0
    private val bindingsByRootAndName = mutableMapOf<String, MutableMap<String, PropertyMixer>>()
    private val controlInterpolants = mutableListOf<Interpolant>() // same game as above
    private var nActiveControlInterpolants = 0
    private val controlInterpolantIndices = mutableMapOf<Interpolant, Int>()

    private var accuIndex = 0

    /** The global mixer time in seconds, starting with `0` on the mixer's creation. */
    var time = 0.0

    /** A scaling factor for the global time. A value of `0` pauses all animations, negative values reverse them. */
    var timeScale = 1.0

    init {
        rootUuid(root)
    }

    /** Returns the numbers of cached actions, property mixers and control interpolants, and how many are in use. */
    val stats: Stats
        get() = Stats(
            Usage(actions.size, nActiveActions),
            Usage(bindings.size, nActiveBindings),
            Usage(controlInterpolants.size, nActiveControlInterpolants),
        )

    private fun bindAction(action: AnimationAction, prototypeAction: AnimationAction?) {
        val root = action.localRoot ?: this.root
        val tracks = action.getClip().tracks
        val bindings = action.propertyBindings
        val interpolants = action.interpolants
        val rootUuid = rootUuid(root)
        val bindingsByName = bindingsByRootAndName.getOrPut(rootUuid) { mutableMapOf() }
        for (i in tracks.indices) {
            val track = tracks[i]
            val trackName = track.name
            var binding = bindingsByName[trackName]
            if (binding != null) {
                ++binding.referenceCount
                bindings[i] = binding
            } else {
                binding = bindings[i]
                if (binding != null) {
                    // existing binding, make sure the cache knows
                    if (binding.cacheIndex == null) {
                        ++binding.referenceCount
                        addInactiveBinding(binding, rootUuid, trackName)
                    }
                    continue
                }
                val path = (prototypeAction?.propertyBindings?.get(i)?.binding as? PropertyBinding)?.parsedPath
                binding = PropertyMixer(PropertyBinding.create(root, trackName, path), track.valueTypeName, track.getValueSize())
                ++binding.referenceCount
                addInactiveBinding(binding, rootUuid, trackName)
                bindings[i] = binding
            }
            interpolants[i].resultBuffer = binding.buffer
        }
    }

    internal fun activateAction(action: AnimationAction) {
        if (!isActiveAction(action)) {
            if (action.cacheIndex == null) {
                // this action has been forgotten by the cache, but the user
                // appears to be still using it -> rebind
                val rootUuid = rootUuid(action.localRoot ?: root)
                val clipUuid = action.getClip().uuid
                val actionsForClip = actionsByClip[clipUuid]
                bindAction(action, actionsForClip?.knownActions?.firstOrNull())
                addInactiveAction(action, clipUuid, rootUuid)
            }
            // increment reference counts / sort out state
            for (binding in action.propertyBindings) {
                binding!!
                if (binding.useCount++ == 0) {
                    lendBinding(binding)
                    binding.saveOriginalState()
                }
            }
            lendAction(action)
        }
    }

    internal fun deactivateAction(action: AnimationAction) {
        if (isActiveAction(action)) {
            // decrement reference counts / sort out state
            for (binding in action.propertyBindings) {
                binding!!
                if (--binding.useCount == 0) {
                    binding.restoreOriginalState()
                    takeBackBinding(binding)
                }
            }
            takeBackAction(action)
        }
    }

    // Memory management for AnimationAction objects

    internal fun isActiveAction(action: AnimationAction): Boolean {
        val index = action.cacheIndex
        return index != null && index < nActiveActions
    }

    private fun addInactiveAction(action: AnimationAction, clipUuid: String, rootUuid: String) {
        var actionsForClip = actionsByClip[clipUuid]
        if (actionsForClip == null) {
            actionsForClip = ActionsForClip(mutableListOf(action))
            action.byClipCacheIndex = 0
            actionsByClip[clipUuid] = actionsForClip
        } else {
            val knownActions = actionsForClip.knownActions
            action.byClipCacheIndex = knownActions.size
            knownActions.add(action)
        }
        action.cacheIndex = actions.size
        actions.add(action)
        actionsForClip.actionByRoot[rootUuid] = action
    }

    private fun removeInactiveAction(action: AnimationAction) {
        val lastInactiveAction = actions[actions.size - 1]
        val cacheIndex = action.cacheIndex!!
        lastInactiveAction.cacheIndex = cacheIndex
        actions[cacheIndex] = lastInactiveAction
        actions.removeAt(actions.size - 1)
        action.cacheIndex = null

        val clipUuid = action.getClip().uuid
        val actionsForClip = actionsByClip[clipUuid]!!
        val knownActionsForClip = actionsForClip.knownActions
        val lastKnownAction = knownActionsForClip[knownActionsForClip.size - 1]
        val byClipCacheIndex = action.byClipCacheIndex!!
        lastKnownAction.byClipCacheIndex = byClipCacheIndex
        knownActionsForClip[byClipCacheIndex] = lastKnownAction
        knownActionsForClip.removeAt(knownActionsForClip.size - 1)
        action.byClipCacheIndex = null

        actionsForClip.actionByRoot.remove(rootUuid(action.localRoot ?: root))
        if (knownActionsForClip.isEmpty()) actionsByClip.remove(clipUuid)
        removeInactiveBindingsForAction(action)
    }

    private fun removeInactiveBindingsForAction(action: AnimationAction) {
        for (binding in action.propertyBindings) {
            binding!!
            if (--binding.referenceCount == 0) removeInactiveBinding(binding)
        }
    }

    private fun lendAction(action: AnimationAction) {
        // [ active actions |  inactive actions  ]
        // [  active actions >| inactive actions ]
        //                 s        a
        //                  <-swap->
        //                 a        s
        val prevIndex = action.cacheIndex!!
        val lastActiveIndex = nActiveActions++
        val firstInactiveAction = actions[lastActiveIndex]
        action.cacheIndex = lastActiveIndex
        actions[lastActiveIndex] = action
        firstInactiveAction.cacheIndex = prevIndex
        actions[prevIndex] = firstInactiveAction
    }

    private fun takeBackAction(action: AnimationAction) {
        // [  active actions  | inactive actions ]
        // [ active actions |< inactive actions  ]
        //        a        s
        //         <-swap->
        //        s        a
        val prevIndex = action.cacheIndex!!
        val firstInactiveIndex = --nActiveActions
        val lastActiveAction = actions[firstInactiveIndex]
        action.cacheIndex = firstInactiveIndex
        actions[firstInactiveIndex] = action
        lastActiveAction.cacheIndex = prevIndex
        actions[prevIndex] = lastActiveAction
    }

    // Memory management for PropertyMixer objects

    private fun addInactiveBinding(binding: PropertyMixer, rootUuid: String, trackName: String) {
        val bindingByName = bindingsByRootAndName.getOrPut(rootUuid) { mutableMapOf() }
        bindingByName[trackName] = binding
        binding.cacheRootUuid = rootUuid
        binding.cacheTrackName = trackName
        binding.cacheIndex = bindings.size
        bindings.add(binding)
    }

    private fun removeInactiveBinding(binding: PropertyMixer) {
        val rootUuid = binding.cacheRootUuid
        val trackName = binding.cacheTrackName
        val bindingByName = bindingsByRootAndName[rootUuid]
        val lastInactiveBinding = bindings[bindings.size - 1]
        val cacheIndex = binding.cacheIndex!!
        lastInactiveBinding.cacheIndex = cacheIndex
        bindings[cacheIndex] = lastInactiveBinding
        bindings.removeAt(bindings.size - 1)
        binding.cacheIndex = null
        if (bindingByName != null) {
            bindingByName.remove(trackName)
            if (bindingByName.isEmpty()) bindingsByRootAndName.remove(rootUuid)
        }
    }

    private fun lendBinding(binding: PropertyMixer) {
        val prevIndex = binding.cacheIndex!!
        val lastActiveIndex = nActiveBindings++
        val firstInactiveBinding = bindings[lastActiveIndex]
        binding.cacheIndex = lastActiveIndex
        bindings[lastActiveIndex] = binding
        firstInactiveBinding.cacheIndex = prevIndex
        bindings[prevIndex] = firstInactiveBinding
    }

    private fun takeBackBinding(binding: PropertyMixer) {
        val prevIndex = binding.cacheIndex!!
        val firstInactiveIndex = --nActiveBindings
        val lastActiveBinding = bindings[firstInactiveIndex]
        binding.cacheIndex = firstInactiveIndex
        bindings[firstInactiveIndex] = binding
        lastActiveBinding.cacheIndex = prevIndex
        bindings[prevIndex] = lastActiveBinding
    }

    // Memory management of Interpolants for weight and time scale

    internal fun lendControlInterpolant(): Interpolant {
        val lastActiveIndex = nActiveControlInterpolants++
        var interpolant = controlInterpolants.getOrNull(lastActiveIndex)
        if (interpolant == null) {
            interpolant = LinearInterpolant(DoubleArray(2), DoubleArray(2), 1, controlInterpolantsResultBuffer)
            controlInterpolantIndices[interpolant] = lastActiveIndex
            controlInterpolants.add(interpolant)
        }
        return interpolant
    }

    internal fun takeBackControlInterpolant(interpolant: Interpolant) {
        val prevIndex = controlInterpolantIndices.getValue(interpolant)
        val firstInactiveIndex = --nActiveControlInterpolants
        val lastActiveInterpolant = controlInterpolants[firstInactiveIndex]
        controlInterpolantIndices[interpolant] = firstInactiveIndex
        controlInterpolants[firstInactiveIndex] = interpolant
        controlInterpolantIndices[lastActiveInterpolant] = prevIndex
        controlInterpolants[prevIndex] = lastActiveInterpolant
    }

    /**
     * Returns the action that plays [clip] on [optionalRoot], or on the root of this mixer when it is null,
     * creating it when the mixer has none for the same root and blend mode. [blendMode] defaults to the blend
     * mode of the clip. Calling it again with the same arguments returns the same action.
     */
    fun clipAction(clip: AnimationClip, optionalRoot: Any? = null, blendMode: AnimationBlendMode? = null): AnimationAction =
        clipAction(clip, clip.uuid, optionalRoot, blendMode)!!

    /**
     * Returns the action that plays the clip called [clipName] in the animations of the root, or the clip whose
     * UUID is [clipName] among those this mixer already knows, as [clipAction] does with a clip. Returns null
     * when no clip is found. From JavaScript, call it as `clipActionByName()`.
     */
    @JsName("clipActionByName")
    fun clipAction(clipName: String, optionalRoot: Any? = null, blendMode: AnimationBlendMode? = null): AnimationAction? {
        val clip = findClip(optionalRoot ?: root, clipName)
        return clipAction(clip, clip?.uuid ?: clipName, optionalRoot, blendMode)
    }

    private fun clipAction(
        clip: AnimationClip?,
        clipUuid: String,
        optionalRoot: Any?,
        blendMode: AnimationBlendMode?,
    ): AnimationAction? {
        val root = optionalRoot ?: this.root
        val rootUuid = rootUuid(root)
        var clipObject = clip
        val actionsForClip = actionsByClip[clipUuid]
        var prototypeAction: AnimationAction? = null
        val mode = blendMode ?: clipObject?.blendMode ?: AnimationBlendMode.Normal
        if (actionsForClip != null) {
            val existingAction = actionsForClip.actionByRoot[rootUuid]
            if (existingAction != null && existingAction.blendMode == mode) return existingAction
            // we know the clip, so we don't have to parse all
            // the bindings again but can just copy
            prototypeAction = actionsForClip.knownActions[0]
            // also, take the clip from the prototype action
            if (clipObject == null) clipObject = prototypeAction.getClip()
        }
        // clip must be known when specified via string
        if (clipObject == null) return null
        // allocate all resources required to run it
        val newAction = AnimationAction(this, clipObject, optionalRoot, mode)
        bindAction(newAction, prototypeAction)
        // and make the action known to the memory manager
        addInactiveAction(newAction, clipUuid, rootUuid)
        return newAction
    }

    /** Returns the existing action that plays [clip] on [optionalRoot], or on the root of this mixer, or null. */
    fun existingAction(clip: AnimationClip, optionalRoot: Any? = null): AnimationAction? =
        actionsByClip[clip.uuid]?.actionByRoot?.get(rootUuid(optionalRoot ?: root))

    /**
     * Returns the existing action that plays the clip called [clipName] in the animations of the root, or whose
     * UUID is [clipName], or null. From JavaScript, call it as `existingActionByName()`.
     */
    @JsName("existingActionByName")
    fun existingAction(clipName: String, optionalRoot: Any? = null): AnimationAction? {
        val root = optionalRoot ?: this.root
        val clipUuid = findClip(root, clipName)?.uuid ?: clipName
        return actionsByClip[clipUuid]?.actionByRoot?.get(rootUuid(root))
    }

    /** Deactivates all scheduled actions of this mixer. Returns this mixer. */
    fun stopAllAction(): AnimationMixer {
        for (i in nActiveActions - 1 downTo 0) actions[i].stop()
        return this
    }

    /**
     * Advances the global mixer time by [deltaTime] seconds, scaled by [timeScale], updates the scheduled
     * actions and sets the animated properties. Returns this mixer.
     */
    fun update(deltaTime: Double): AnimationMixer {
        val delta = deltaTime * timeScale
        val actions = actions
        val nActions = nActiveActions
        time += delta
        val time = time
        val timeDirection = sign(delta)
        accuIndex = accuIndex xor 1
        val accuIndex = accuIndex
        // run active actions
        for (i in 0 until nActions) actions[i].update(time, delta, timeDirection, accuIndex)
        // update scene graph
        val bindings = bindings
        val nBindings = nActiveBindings
        for (i in 0 until nBindings) bindings[i].apply(accuIndex)
        return this
    }

    /**
     * Sets the global mixer time to [time] seconds and updates the animations accordingly, as when jumping
     * to a point of an animation. Each action restarts from zero before the update. Returns this mixer.
     */
    fun setTime(time: Double): AnimationMixer {
        this.time = 0.0 // Zero out time attribute for AnimationMixer object;
        for (action in actions) action.time = 0.0 // Zero out time attribute for all associated AnimationAction objects.
        return update(time) // Update used to set exact time. Returns "this" AnimationMixer object.
    }

    /** Returns the root object of this mixer: an `Object3D` or an [AnimationObjectGroup]. */
    fun getRoot(): Any = root

    /** Deallocates the actions and bindings created for [clip]. Its actions are stopped first. */
    fun uncacheClip(clip: AnimationClip) {
        val actions = actions
        val clipUuid = clip.uuid
        val actionsForClip = actionsByClip[clipUuid] ?: return
        // note: just calling removeInactiveAction would mess up the
        // iteration state and also require updating the state we can
        // just throw away
        for (action in actionsForClip.knownActions) {
            deactivateAction(action)
            val cacheIndex = action.cacheIndex!!
            val lastInactiveAction = actions[actions.size - 1]
            lastInactiveAction.cacheIndex = cacheIndex
            actions[cacheIndex] = lastInactiveAction
            actions.removeAt(actions.size - 1)
            // Three.js clears the indices first, which leaves an action that was the last one cached.
            action.cacheIndex = null
            action.byClipCacheIndex = null
            removeInactiveBindingsForAction(action)
        }
        actionsByClip.remove(clipUuid)
    }

    /**
     * Deallocates the actions and bindings created for [root]. Its actions are stopped and its properties
     * are restored first.
     */
    fun uncacheRoot(root: Any) {
        val rootUuid = rootUuid(root)
        for (actionsForClip in actionsByClip.values.toList()) {
            val action = actionsForClip.actionByRoot[rootUuid] ?: continue
            deactivateAction(action)
            removeInactiveAction(action)
        }
        val bindingByName = bindingsByRootAndName[rootUuid] ?: return
        for (binding in bindingByName.values.toList()) {
            binding.restoreOriginalState()
            removeInactiveBinding(binding)
        }
    }

    /** Deallocates the action that plays [clip] on [optionalRoot], or on the root of this mixer. It is stopped first. */
    fun uncacheAction(clip: AnimationClip, optionalRoot: Any? = null) {
        val action = existingAction(clip, optionalRoot) ?: return
        deactivateAction(action)
        removeInactiveAction(action)
    }

    /**
     * Deallocates the action that plays the clip called [clipName], as [existingAction] finds it. It is stopped
     * first. From JavaScript, call it as `uncacheActionByName()`.
     */
    @JsName("uncacheActionByName")
    fun uncacheAction(clipName: String, optionalRoot: Any? = null) {
        val action = existingAction(clipName, optionalRoot) ?: return
        deactivateAction(action)
        removeInactiveAction(action)
    }

    /** Returns the clip called [name] in the animations of [root], or null for an [AnimationObjectGroup]. */
    private fun findClip(root: Any, name: String): AnimationClip? =
        (root as? Object3D)?.let { AnimationClip.findByName(it, name) }

    private companion object {
        val controlInterpolantsResultBuffer = DoubleArray(1)

        fun rootUuid(root: Any): String = when (root) {
            is Object3D -> root.uuid
            is AnimationObjectGroup -> root.uuid
            else -> throw IllegalArgumentException(
                "THREE.AnimationMixer: The root must be an Object3D or an AnimationObjectGroup.",
            )
        }
    }
}
