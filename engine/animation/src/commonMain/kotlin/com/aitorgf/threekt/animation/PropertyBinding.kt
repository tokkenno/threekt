@file:OptIn(ExperimentalJsStatic::class)

package com.aitorgf.threekt.animation

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.objects.Bone
import com.aitorgf.threekt.objects.SkinnedMesh
import kotlin.js.ExperimentalJsStatic
import kotlin.js.JsExport
import kotlin.js.JsStatic

/**
 * Holds a reference to a real property in the scene graph, found from the name of a keyframe track; used
 * internally by [AnimationMixer].
 *
 * The binding is resolved on first access, or by [bind]: the node is searched below [rootNode] by name or
 * UUID, then the object named in the path, such as `material`, then the property. When something is not
 * found, the problem is reported and the binding reads and writes nothing until it is bound again.
 *
 * Deviations from Three.js:
 * - Properties are not looked up by name at run time. Each property name is resolved to a typed
 *   [AnimatedProperty] by the resolvers added with [addPropertyResolver], and then by those of the core
 *   classes: the transform, `visible` and the other flags of `Object3D`, `morphTargetInfluences`, the
 *   numbers, flags and colors of the built-in materials, lights and cameras, and the UV transform of
 *   textures. Objects named in the path, such as `material`, `materials`, `bones` and `map`, are resolved
 *   the same way, with [addObjectResolver].
 * - Materials have no version to increase after a change, so only objects get `matrixWorldNeedsUpdate`.
 * - [ParsedPath] replaces the untyped object returned by [parseTrackName], and the [AnimationBinding]
 *   interface is the common type of a binding and a [Composite].
 *
 * @param rootNode The object below which the node of the path is searched.
 * @param path The track name that refers to the property.
 * @param parsedPath The parsed [path], or null to parse it.
 * @throws IllegalArgumentException if [path] cannot be parsed.
 */
@JsExport
class PropertyBinding(
    val rootNode: Object3D,
    override val path: String,
    parsedPath: ParsedPath? = null,
) : AnimationBinding {
    /** The parts of a track name, as returned by [parseTrackName]. */
    data class ParsedPath(
        /** The name or UUID of the node, or null for the root itself. */
        val nodeName: String?,
        /** The object of the node that holds the property, such as `material`, or null for the node itself. */
        val objectName: String?,
        /** The element of the object, such as the index of a material, or null for the whole object. */
        val objectIndex: String?,
        /** The name of the property. */
        val propertyName: String,
        /** The element of the property, such as a vector component or a morph target name, or null. */
        val propertyIndex: String?,
    )

    /** The parts of [path]. */
    val parsedPath: ParsedPath = parsedPath ?: parseTrackName(path)

    /** The object that owns the animated property, or null when it has not been found. */
    var node: Object3D? = findNode(rootNode, this.parsedPath.nodeName)
        private set

    /** The object whose property is animated: [node] or an object of it, such as its material. */
    var targetObject: Any? = null
        private set

    /** The accessor of the bound property, or null when the binding is not bound or the property was not found. */
    var resolvedProperty: AnimatedProperty? = null
        private set

    private var bound = false
    private var setsMatrixWorldNeedsUpdate = false

    override fun getValue(buffer: DoubleArray, offset: Int) {
        if (!bound) bind()
        resolvedProperty?.getValue(buffer, offset)
    }

    override fun setValue(buffer: DoubleArray, offset: Int) {
        if (!bound) bind()
        val property = resolvedProperty ?: return
        property.setValue(buffer, offset)
        if (setsMatrixWorldNeedsUpdate) (targetObject as Object3D).matrixWorldNeedsUpdate = true
    }

    /** Resolves the node, the object and the property of [path], reporting the first one that is not found. */
    override fun bind() {
        var targetObject: Any? = node
        val parsedPath = parsedPath
        val objectName = parsedPath.objectName
        val propertyName = parsedPath.propertyName
        val propertyIndex = parsedPath.propertyIndex

        if (targetObject == null) {
            targetObject = findNode(rootNode, parsedPath.nodeName)
            node = targetObject
        }

        // set fail state so we can just 'return' on error
        bound = true
        resolvedProperty = null
        this.targetObject = null
        setsMatrixWorldNeedsUpdate = false

        // ensure there is a value node
        if (targetObject == null) {
            Logger.w(tag = "engine:animation/PropertyBinding") { "No target node found for track: $path." }
            return
        }

        if (objectName != null) {
            val objectIndex = parsedPath.objectIndex
            targetObject = resolveObject(targetObject, objectName) ?: run {
                Logger.e(tag = "engine:animation/PropertyBinding") { "Can not bind to $objectName of node for track: $path." }
                return
            }
            if (objectIndex != null) {
                // support resolving bone names into indices.
                val boneIndex = if (objectName == "bones" && targetObject is Array<*>) {
                    targetObject.indexOfFirst { (it as? Bone)?.name == objectIndex }.takeIf { it >= 0 }
                } else {
                    null
                }
                val index = boneIndex ?: objectIndex.toIntOrNull()
                targetObject = when (targetObject) {
                    is Array<*> -> index?.let { targetObject.getOrNull(it) }
                    is List<*> -> index?.let { targetObject.getOrNull(it) }
                    else -> null
                } ?: run {
                    Logger.e(tag = "engine:animation/PropertyBinding") { "Trying to bind to objectIndex of objectName, but is undefined: $path." }
                    return
                }
            }
        }

        // resolve property
        val nodeProperty = resolveProperty(targetObject, propertyName) ?: run {
            Logger.e(tag = "engine:animation/PropertyBinding") {
                "Trying to update property for track: ${parsedPath.nodeName}.$propertyName but it wasn't found."
            }
            return
        }

        // access a sub element of the property array (only primitives are supported right now)
        val property = if (propertyIndex != null) {
            nodeProperty.element(propertyIndex) ?: run {
                Logger.e(tag = "engine:animation/PropertyBinding") { "Can not bind to element $propertyIndex of $propertyName for track: $path." }
                return
            }
        } else {
            nodeProperty
        }

        // determine versioning scheme
        this.targetObject = targetObject
        setsMatrixWorldNeedsUpdate = targetObject is Object3D
        resolvedProperty = property
    }

    override fun unbind() {
        node = null
        bound = false
        resolvedProperty = null
        targetObject = null
    }

    /**
     * A binding of one path for every object of an [AnimationObjectGroup] that is in use. Values are read
     * from the first object and written to all of them.
     */
    class Composite(
        private val targetGroup: AnimationObjectGroup,
        override val path: String,
        optionalParsedPath: ParsedPath? = null,
    ) : AnimationBinding {
        private val bindings: MutableList<PropertyBinding?> =
            targetGroup.subscribe(path, optionalParsedPath ?: parseTrackName(path))

        override fun getValue(buffer: DoubleArray, offset: Int) {
            bind() // bind all binding
            // and only call .getValue on the first
            bindings.getOrNull(targetGroup.nCachedObjects)?.getValue(buffer, offset)
        }

        override fun setValue(buffer: DoubleArray, offset: Int) {
            for (i in targetGroup.nCachedObjects until bindings.size) bindings[i]?.setValue(buffer, offset)
        }

        override fun bind() {
            for (i in targetGroup.nCachedObjects until bindings.size) bindings[i]?.bind()
        }

        override fun unbind() {
            for (i in targetGroup.nCachedObjects until bindings.size) bindings[i]?.unbind()
        }
    }

    companion object {
        // Characters [].:/ are reserved for track binding syntax.
        private const val RESERVED_CHARS_RE = "\\[\\]\\.:\\/"
        private val reservedRe = Regex("[$RESERVED_CHARS_RE]")

        // Attempts to allow node names from any language by excluding the reserved characters and matching
        // everything else.
        private const val WORD_CHAR = "[^$RESERVED_CHARS_RE]"
        private const val WORD_CHAR_OR_DOT = "[^\\[\\]:\\/]"

        // Parent directories, delimited by '/' or ':'. Currently unused, but must be matched to parse the rest
        // of the track name.
        private const val DIRECTORY_RE = "((?:$WORD_CHAR+[\\/:])*)"

        // Target node. May contain word characters (a-zA-Z0-9_) and '.' or '-'.
        private const val NODE_RE = "($WORD_CHAR_OR_DOT+)?"

        // Object on target node, and accessor. May not contain reserved characters. Accessor may contain any
        // character except closing bracket.
        private const val OBJECT_RE = "(?:\\.($WORD_CHAR+)(?:\\[(.+)\\])?)?"

        // Property and accessor. May not contain reserved characters. Accessor may contain any non-bracket
        // characters.
        private const val PROPERTY_RE = "\\.($WORD_CHAR+)(?:\\[(.+)\\])?"

        private val trackRe = Regex("^$DIRECTORY_RE$NODE_RE$OBJECT_RE$PROPERTY_RE$")

        private val supportedObjectNames = listOf("material", "materials", "bones", "map")

        private val propertyResolvers = mutableListOf<(Any, String) -> AnimatedProperty?>()
        private val objectResolvers = mutableListOf<(Any, String) -> Any?>()

        /**
         * Returns a [PropertyBinding] for [root], or a [Composite] when [root] is an [AnimationObjectGroup].
         *
         * @throws IllegalArgumentException if [root] is neither an `Object3D` nor an animation object group,
         * or if [path] cannot be parsed.
         */
        @JsStatic
        fun create(root: Any, path: String, parsedPath: ParsedPath? = null): AnimationBinding = when (root) {
            is AnimationObjectGroup -> Composite(root, path, parsedPath)
            is Object3D -> PropertyBinding(root, path, parsedPath)
            else -> throw IllegalArgumentException("THREE.PropertyBinding: The root must be an Object3D or an AnimationObjectGroup.")
        }

        /** Replaces whitespace with underscores and removes reserved characters from [name], for [parseTrackName]. */
        @JsStatic
        fun sanitizeNodeName(name: String): String = name.replace(Regex("\\s"), "_").replace(reservedRe, "")

        /**
         * Parses [trackName], the path of an animated property. Matches strings in the following forms:
         *
         * - `nodeName.property`
         * - `nodeName.property[accessor]`
         * - `nodeName.material.property[accessor]`
         * - `uuid.property[accessor]`
         * - `uuid.objectName[objectIndex].propertyName[propertyIndex]`
         * - `parentName/nodeName.property`
         * - `parentName/parentName/nodeName.property[index]`
         * - `.bone[Armature.DEF_cog].position`
         * - `scene:helium_balloon_model:helium_balloon_model.position`
         *
         * @throws IllegalArgumentException if [trackName] does not match these forms.
         */
        @JsStatic
        fun parseTrackName(trackName: String): ParsedPath {
            val matches = trackRe.find(trackName)
                ?: throw IllegalArgumentException("THREE.PropertyBinding: Cannot parse trackName: $trackName")
            var nodeName = matches.groups[2]?.value
            var objectName = matches.groups[3]?.value
            val propertyName = matches.groups[5]?.value
            val lastDot = nodeName?.lastIndexOf('.') ?: -1
            if (nodeName != null && lastDot != -1) {
                val candidate = nodeName.substring(lastDot + 1)
                // Object names must be checked against an allowlist. Otherwise, there is no way to parse
                // 'foo.bar.baz': 'baz' must be a property, but 'bar' could be the objectName, or part of a
                // nodeName (which can include '.' characters).
                if (candidate in supportedObjectNames) {
                    nodeName = nodeName.substring(0, lastDot)
                    objectName = candidate
                }
            }
            if (propertyName.isNullOrEmpty()) {
                throw IllegalArgumentException("THREE.PropertyBinding: can not parse propertyName from trackName: $trackName")
            }
            return ParsedPath(
                nodeName?.ifEmpty { null },
                objectName?.ifEmpty { null },
                matches.groups[4]?.value,
                propertyName,
                matches.groups[6]?.value,
            )
        }

        /**
         * Returns [root] when [nodeName] is null, empty, `.`, or the name or UUID of [root]; otherwise the
         * first descendant, depth first, whose name or UUID is [nodeName], or null when there is none.
         */
        @JsStatic
        fun findNode(root: Object3D, nodeName: String?): Object3D? {
            if (nodeName == null || nodeName == "" || nodeName == "." || nodeName == root.name || nodeName == root.uuid) {
                return root
            }
            // search into skeleton bones.
            if (root is SkinnedMesh) {
                val bone = root.skeleton?.getBoneByName(nodeName)
                if (bone != null) return bone
            }
            // search into node subtree.
            fun searchNodeSubtree(children: List<Object3D>): Object3D? {
                for (childNode in children) {
                    if (childNode.name == nodeName || childNode.uuid == nodeName) return childNode
                    val result = searchNodeSubtree(childNode.children)
                    if (result != null) return result
                }
                return null
            }
            return searchNodeSubtree(root.children)
        }

        /**
         * Adds [resolver] to the resolvers that find the property called by its second argument on the object
         * given as its first, returning null when they do not know it. Resolvers added later are tried first,
         * and the resolvers of the core classes last.
         */
        @JsStatic
        fun addPropertyResolver(resolver: (target: Any, propertyName: String) -> AnimatedProperty?) {
            propertyResolvers.add(0, resolver)
        }

        /** Removes a resolver added with [addPropertyResolver]. */
        @JsStatic
        fun removePropertyResolver(resolver: (target: Any, propertyName: String) -> AnimatedProperty?) {
            propertyResolvers.remove(resolver)
        }

        /**
         * Adds [resolver] to the resolvers that find the object called by its second argument, such as
         * `material`, on the node given as its first, returning null when they do not know it. An object with
         * elements, for track names such as `.materials[1].opacity`, is returned as an array or a list.
         * Resolvers added later are tried first, and the resolvers of the core classes last.
         */
        @JsStatic
        fun addObjectResolver(resolver: (node: Any, objectName: String) -> Any?) {
            objectResolvers.add(0, resolver)
        }

        /** Removes a resolver added with [addObjectResolver]. */
        @JsStatic
        fun removeObjectResolver(resolver: (node: Any, objectName: String) -> Any?) {
            objectResolvers.remove(resolver)
        }

        private fun resolveProperty(target: Any, propertyName: String): AnimatedProperty? {
            for (resolver in propertyResolvers) resolver(target, propertyName)?.let { return it }
            return CoreProperties.property(target, propertyName)
        }

        private fun resolveObject(node: Any, objectName: String): Any? {
            for (resolver in objectResolvers) resolver(node, objectName)?.let { return it }
            return CoreProperties.child(node, objectName)
        }
    }
}
