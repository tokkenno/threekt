package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.core.BufferAttribute
import com.aitorgf.threekt.core.BufferGeometry
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.objects.Group
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.textures.Texture
import kotlin.js.JsExport

/** The parsed glTF. Scenes, animations and resource lookups reuse the parser's cached objects. */
@JsExport
class GLTF internal constructor(private val parser: GLTFParser) {
    /** Whether the document declares the Draco mesh compression extension. */
    val usesDraco: Boolean get() = json.strings("extensionsUsed")?.contains("KHR_draco_mesh_compression") == true

    /** The main scene selected by the document. */
    val scene: Group get() = parser.scene
    /** All declared scenes, in document order. */
    val scenes: Array<Group> get() = parser.scenes.copyOf()
    /** Clips targeting the nodes of the main scene. */
    val animations: Array<AnimationClip> get() = parser.animations.copyOf()
    /** The original JSON tree, including application-specific extensions. A string `type` is the node name. */
    val json: ObjectNode get() = parser.json

    /** Returns the geometry built for a mesh primitive. Clone before editing it. */
    fun loadGeometry(mesh: Int, primitive: Int = 0): BufferGeometry = parser.loadGeometry(mesh, primitive)
    /** Returns an accessor decoded as an engine attribute, with its normalization flag preserved. */
    fun loadAccessor(index: Int): BufferAttribute = parser.loadAccessor(index)
    /** Returns the material for a material definition. */
    fun loadMaterial(index: Int): Material = parser.materials.loadMaterial(index, false, false)
    /** Returns the names in KHR_materials_variants, when present. */
    val materialVariants: Array<String> get() = json.extension("KHR_materials_variants")?.objects("variants")
        ?.map { it.read("name", "") }?.toTypedArray() ?: emptyArray()
    /** Resolves a variant for a primitive, falling back to its original material. */
    fun loadVariantMaterial(mesh: Int, primitive: Int, variant: String): Material = parser.loadVariantMaterial(mesh, primitive, variant)
    /** Returns the source image as a texture for use with application-defined materials. */
    fun loadImage(index: Int): Texture = parser.materials.loadImage(index)
    /** Resolves a clip to custom target names or UUIDs, for example when animating a copy of a mesh. */
    fun loadAnimation(index: Int, targetName: (node: Int) -> String): AnimationClip =
        parser.loadAnimation(index) { node, path ->
            if (path == "weights" && parser.json.objects("nodes")[node].value("mesh") == null) emptyList()
            else listOf(targetName(node))
        }
}
