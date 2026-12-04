package com.aitorgf.threekt.serializers

import kotlin.js.JsExport

/**
 * An engine object that describes itself as a tree of serialized nodes, independent of any file format, and
 * can be restored from that tree. Format serializers, such as the JSON one, and [SerializedNode.binary]
 * translate the tree without knowing the engine classes. Replaces Three.js `toJSON()` and the parsing of
 * `ObjectLoader`.
 */
@JsExport
interface Serializable {
    /**
     * Returns a new tree describing this object: an [ObjectNode] named after its class, whose children are
     * its properties. Subclasses append their properties to the node of their parent class. Later changes
     * to this object do not affect the returned tree.
     *
     * Enums are written by name, colors as their linear `[r, g, b]` components, and vectors, groups and
     * clipping planes as flat number arrays. Attribute elements are written as stored, without
     * normalization, and interleaved attributes are de-interleaved. Objects referred to from several places,
     * such as a shared material, are repeated under each. `userData`, shader uniforms and platform images
     * without a URL are not serialized.
     */
    fun serialize(): ObjectNode

    /**
     * Restores this object to the state described by [node], as returned by [serialize], and keeps its
     * identity. Missing value properties keep their current values, so a tree from an older version still
     * applies; missing object properties, such as a texture map, are cleared.
     *
     * Referred objects are restored in place when the current one has the class named by the node, such as
     * the geometry of a mesh, and otherwise replaced with a new instance from [SerializableTypes]. Objects
     * that were shared before serialization are separate afterwards. Values that a format cannot represent,
     * such as NaN or the infinities in JSON, keep their current values. Values derived from others, such as
     * the reflectivity of a physical material, are not restored again. Objects with a fixed size, such as
     * buffer attributes, data textures and the instance matrices of an instanced mesh, keep it, so the node
     * must have the same size; a geometry creates new attributes instead when the sizes differ.
     *
     * @throws IllegalArgumentException if [node] is not an [ObjectNode], if it refers to a class that
     * [SerializableTypes] cannot create, or if it does not match the fixed size of this object.
     */
    fun deserialize(node: SerializedNode)
}
