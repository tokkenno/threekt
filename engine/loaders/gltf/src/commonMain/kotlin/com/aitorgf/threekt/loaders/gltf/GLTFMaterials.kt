package com.aitorgf.threekt.loaders.gltf

import com.aitorgf.threekt.loaders.textures.KTX2Loader
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.materials.MeshBasicMaterial
import com.aitorgf.threekt.materials.MeshPhysicalMaterial
import com.aitorgf.threekt.materials.Side
import com.aitorgf.threekt.math.Color
import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.textures.ImageTextureDecoder
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureFilter
import com.aitorgf.threekt.textures.Wrapping

internal class GLTFMaterials(
    private val json: ObjectNode,
    private val data: GLTFAccessors,
    private val ktx2Loader: KTX2Loader?,
) {
    private val images = mutableMapOf<Int, Texture>()
    private val textures = mutableMapOf<Triple<Int, ColorSpace, ObjectNode?>, Texture>()
    private val materials = mutableMapOf<Triple<Int, Boolean, Boolean>, Material>()

    fun loadImage(index: Int): Texture = images.getOrPut(index) { decodeImage(index) }

    private fun decodeImage(index: Int): Texture {
        val image = json.objects("images")[index]
        val uri = image.value("uri") as? String
        val bytes = if (uri == null) data.loadBufferView(image.read("bufferView", -1)) else data.resource(uri)
        val mime = image.value("mimeType") as? String ?: when {
            uri?.startsWith("data:") == true -> uri.substringAfter(':').substringBefore(';')
            uri?.endsWith(".webp", true) == true -> "image/webp"
            uri?.endsWith(".avif", true) == true -> "image/avif"
            uri?.endsWith(".png", true) == true -> "image/png"
            else -> "image/jpeg"
        }
        val texture = if (mime == "image/ktx2" || uri?.endsWith(".ktx2", true) == true) {
            requireNotNull(ktx2Loader) { "GLTFLoader: KTX2 textures require a KTX2Loader." }.parse(bytes)
        } else ImageTextureDecoder.decode(bytes, mime)
        return texture.apply { flipY = false }
    }

    private fun wrapping(value: Int): Wrapping = when (value) {
        33071 -> Wrapping.ClampToEdge
        33648 -> Wrapping.MirroredRepeat
        else -> Wrapping.Repeat
    }

    private fun filter(value: Int): TextureFilter = when (value) {
        9728 -> TextureFilter.Nearest
        9729 -> TextureFilter.Linear
        9984 -> TextureFilter.NearestMipmapNearest
        9985 -> TextureFilter.LinearMipmapNearest
        9986 -> TextureFilter.NearestMipmapLinear
        else -> TextureFilter.LinearMipmapLinear
    }

    private fun texture(info: ObjectNode?, color: Boolean = false): Texture? {
        if (info == null) return null
        val index = info.read("index", -1)
        val space = if (color) ColorSpace.SRGB else ColorSpace.None
        val transform = info.extension("KHR_texture_transform")
        val key = Triple(index, space, if (transform != null || info.read("texCoord", 0) != 0) info else null)
        return textures.getOrPut(key) {
            val source = json.objects("textures")[index]
            val basis = source.extension("KHR_texture_basisu").takeIf { ktx2Loader != null || source.read("source", -1) < 0 }
            val alternative = basis ?: source.extension("EXT_texture_avif") ?: source.extension("EXT_texture_webp")
            val image = alternative?.read("source", -1) ?: source.read("source", -1)
            val sampler = json.objects("samplers").getOrNull(source.read("sampler", -1))
            decodeImage(image).apply {
                colorSpace = space
                wrapS = wrapping(sampler?.read("wrapS", 10497) ?: 10497)
                wrapT = wrapping(sampler?.read("wrapT", 10497) ?: 10497)
                minFilter = filter(sampler?.read("minFilter", 9987) ?: 9987)
                magFilter = filter(sampler?.read("magFilter", 9729) ?: 9729)
                generateMipmaps = minFilter != TextureFilter.Nearest && minFilter != TextureFilter.Linear
                transform?.doubles("offset")?.let { offset.set(it[0], it[1]) }
                transform?.doubles("scale")?.let { repeat.set(it[0], it[1]) }
                rotation = transform?.read("rotation", 0.0) ?: 0.0
            }
        }
    }

    fun loadMaterial(index: Int, vertexColors: Boolean, flat: Boolean): Material =
        materials.getOrPut(Triple(index, vertexColors, flat)) {
            val source = json.objects("materials").getOrNull(index) ?: ObjectNode("", emptyList())
            val pbr = source.child("pbrMetallicRoughness")
            val factor = pbr?.doubles("baseColorFactor")
            val color = if (factor == null) Color(1.0, 1.0, 1.0) else Color(factor[0], factor[1], factor[2])
            val map = texture(pbr?.child("baseColorTexture"), true)
            val material = if (source.extension("KHR_materials_unlit") != null) {
                MeshBasicMaterial(color, map)
            } else {
                MeshPhysicalMaterial(color).apply {
                    this.map = map
                    this.flatShading = flat
                    metalness = pbr?.read("metallicFactor", 1.0) ?: 1.0
                    roughness = pbr?.read("roughnessFactor", 1.0) ?: 1.0
                    metalnessMap = texture(pbr?.child("metallicRoughnessTexture"))
                    roughnessMap = metalnessMap
                    source.doubles("emissiveFactor")?.let { emissive.set(it[0], it[1], it[2]) }
                    emissiveMap = texture(source.child("emissiveTexture"), true)
                    val normal = source.child("normalTexture")
                    normalMap = texture(normal)
                    normalScale.setScalar(normal?.read("scale", 1.0) ?: 1.0)
                    val occlusion = source.child("occlusionTexture")
                    aoMap = texture(occlusion)
                    aoMapIntensity = occlusion?.read("strength", 1.0) ?: 1.0
                    applyPhysicalExtensions(this, source)
                }
            }
            material.opacity = factor?.getOrNull(3) ?: 1.0
            material.vertexColors = vertexColors
            if (source.read("doubleSided", false)) material.side = Side.Double
            when (source.read("alphaMode", "OPAQUE")) {
                "BLEND" -> { material.transparent = true; material.depthWrite = false }
                "MASK" -> material.alphaTest = source.read("alphaCutoff", 0.5)
            }
            material
        }

    private fun applyPhysicalExtensions(material: MeshPhysicalMaterial, source: ObjectNode) = with(material) {
        fun ext(name: String) = source.extension("KHR_materials_$name")
        fun scalar(group: String, key: String, default: Double) = ext(group)?.read(key, default) ?: default
        fun map(group: String, key: String, color: Boolean = false) = texture(ext(group)?.child(key), color)
        fun color(group: String, key: String, target: Color) {
            ext(group)?.doubles(key)?.let { target.set(it[0], it[1], it[2]) }
        }

        transmission = scalar("transmission", "transmissionFactor", 0.0)
        thickness = scalar("volume", "thicknessFactor", 0.0)
        attenuationDistance = scalar("volume", "attenuationDistance", Double.POSITIVE_INFINITY)
        color("volume", "attenuationColor", attenuationColor)
        ior = scalar("ior", "ior", 1.5)
        dispersion = scalar("dispersion", "dispersion", 0.0)
        iridescence = scalar("iridescence", "iridescenceFactor", 0.0)
        iridescenceIOR = scalar("iridescence", "iridescenceIor", 1.3)
        iridescenceThicknessMinimum = scalar("iridescence", "iridescenceThicknessMinimum", 100.0)
        iridescenceThicknessMaximum = scalar("iridescence", "iridescenceThicknessMaximum", 400.0)
        sheen = if (ext("sheen") == null) 0.0 else 1.0
        sheenRoughness = scalar("sheen", "sheenRoughnessFactor", 0.0)
        color("sheen", "sheenColorFactor", sheenColor)
        anisotropy = scalar("anisotropy", "anisotropyStrength", 0.0)
        anisotropyRotation = scalar("anisotropy", "anisotropyRotation", 0.0)
        clearcoat = scalar("clearcoat", "clearcoatFactor", 0.0)
        clearcoatRoughness = scalar("clearcoat", "clearcoatRoughnessFactor", 0.0)
        clearcoatNormalScale.setScalar(ext("clearcoat")?.child("clearcoatNormalTexture")?.read("scale", 1.0) ?: 1.0)
        emissiveIntensity = scalar("emissive_strength", "emissiveStrength", 1.0)
        specularIntensity = scalar("specular", "specularFactor", 1.0)
        color("specular", "specularColorFactor", specularColor)
        diffuseRoughness = scalar("diffuse_roughness", "diffuseRoughnessFactor", 0.0)
        transmissionMap = map("transmission", "transmissionTexture")
        thicknessMap = map("volume", "thicknessTexture")
        iridescenceMap = map("iridescence", "iridescenceTexture")
        iridescenceThicknessMap = map("iridescence", "iridescenceThicknessTexture")
        sheenColorMap = map("sheen", "sheenColorTexture", true)
        sheenRoughnessMap = map("sheen", "sheenRoughnessTexture")
        anisotropyMap = map("anisotropy", "anisotropyTexture")
        clearcoatMap = map("clearcoat", "clearcoatTexture")
        clearcoatRoughnessMap = map("clearcoat", "clearcoatRoughnessTexture")
        clearcoatNormalMap = map("clearcoat", "clearcoatNormalTexture")
        specularIntensityMap = map("specular", "specularTexture")
        specularColorMap = map("specular", "specularColorTexture", true)
        diffuseRoughnessMap = map("diffuse_roughness", "diffuseRoughnessTexture")
    }
}

internal fun ObjectNode.child(name: String): ObjectNode? = objects(name).firstOrNull()
internal fun ObjectNode.extension(name: String): ObjectNode? = child("extensions")?.child(name)
