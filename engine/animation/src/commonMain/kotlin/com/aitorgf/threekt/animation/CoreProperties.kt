package com.aitorgf.threekt.animation

import co.touchlab.kermit.Logger
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.boolean
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.color
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.euler
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.number
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.quaternion
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.string
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.vector2
import com.aitorgf.threekt.animation.AnimatedProperty.Companion.vector3
import com.aitorgf.threekt.cameras.Camera
import com.aitorgf.threekt.cameras.OrthographicCamera
import com.aitorgf.threekt.cameras.PerspectiveCamera
import com.aitorgf.threekt.core.Object3D
import com.aitorgf.threekt.lights.*
import com.aitorgf.threekt.materials.*
import com.aitorgf.threekt.objects.*
import com.aitorgf.threekt.textures.Texture

/**
 * The animatable properties and objects of the core classes, which [PropertyBinding] resolves after the
 * resolvers added by applications. Three.js finds them by name at run time.
 */
internal object CoreProperties {
    /** Returns the property [name] of [target], or null when the core does not know it. */
    fun property(target: Any, name: String): AnimatedProperty? = when (target) {
        is Object3D -> objectProperty(target, name)
        is Material -> materialProperty(target, name)
        is Texture -> textureProperty(target, name)
        else -> null
    }

    /**
     * Returns the object [name] of [node], such as its material, or null when the core does not know it.
     * `materials` and the `bones` of the skeleton of a [SkinnedMesh] are returned as arrays, to be indexed by
     * the track name; bones can also be indexed by name.
     */
    fun child(node: Any, name: String): Any? = when (name) {
        "material" -> material(node)
        "materials" -> (node as? Mesh)?.materials
        "bones" -> (node as? SkinnedMesh)?.skeleton?.bones
        "map" -> (node as? Material)?.let(::map) ?: material(node)?.let(::map)
        else -> null
    }

    private fun material(node: Any): Material? = when (node) {
        is Mesh -> node.material
        is Line -> node.material
        is Points -> node.material
        is Sprite -> node.material
        else -> null
    }

    private fun map(material: Material): Texture? = when (material) {
        is MeshBasicMaterial -> material.map
        is MeshLambertMaterial -> material.map
        is MeshPhongMaterial -> material.map
        is MeshStandardMaterial -> material.map
        is MeshToonMaterial -> material.map
        is MeshMatcapMaterial -> material.map
        is MeshDepthMaterial -> material.map
        is MeshDistanceMaterial -> material.map
        is LineBasicMaterial -> material.map
        is PointsMaterial -> material.map
        is SpriteMaterial -> material.map
        else -> null
    }

    private fun objectProperty(target: Object3D, name: String): AnimatedProperty? = when (name) {
        "position" -> vector3(target.position)
        "quaternion" -> quaternion(target.quaternion)
        "rotation" -> euler(target.rotation)
        "scale" -> vector3(target.scale)
        "up" -> vector3(target.up)
        "name" -> string({ target.name }, { target.name = it })
        "visible" -> boolean({ target.visible }, { target.visible = it })
        "castShadow" -> boolean({ target.castShadow }, { target.castShadow = it })
        "receiveShadow" -> boolean({ target.receiveShadow }, { target.receiveShadow = it })
        "frustumCulled" -> boolean({ target.frustumCulled }, { target.frustumCulled = it })
        "matrixAutoUpdate" -> boolean({ target.matrixAutoUpdate }, { target.matrixAutoUpdate = it })
        "renderOrder" -> number({ target.renderOrder.toDouble() }, { target.renderOrder = it.toInt() })
        "morphTargetInfluences" -> morphTargetInfluences(target)
        else -> when (target) {
            is Light -> lightProperty(target, name)
            is Camera -> cameraProperty(target, name)
            is Sprite -> if (name == "center") vector2(target.center) else null
            else -> null
        }
    }

    private fun morphTargetInfluences(target: Object3D): AnimatedProperty? {
        val influences: () -> DoubleArray?
        val dictionary: () -> Map<String, Int>?
        when (target) {
            is Mesh -> {
                influences = { target.morphTargetInfluences }
                dictionary = { target.morphTargetDictionary }
            }
            is Line -> {
                influences = { target.morphTargetInfluences }
                dictionary = { target.morphTargetDictionary }
            }
            is Points -> {
                influences = { target.morphTargetInfluences }
                dictionary = { target.morphTargetDictionary }
            }
            else -> return null
        }
        if (influences() == null) {
            Logger.e(tag = "engine:animation/PropertyBinding") { "Can not bind to morphTargetInfluences because node does not have morph targets." }
            return null
        }
        // support resolving morphTarget names into indices.
        return AnimatedProperty.array(
            { influences() ?: DoubleArray(0) },
            { index -> dictionary()?.get(index) ?: index.toIntOrNull() },
        )
    }

    private fun lightProperty(target: Light, name: String): AnimatedProperty? = when (name) {
        "intensity" -> number({ target.intensity }, { target.intensity = it })
        "color" -> color(target.color)
        else -> when (target) {
            is HemisphereLight -> if (name == "groundColor") color(target.groundColor) else null
            is PointLight -> when (name) {
                "distance" -> number({ target.distance }, { target.distance = it })
                "decay" -> number({ target.decay }, { target.decay = it })
                else -> null
            }
            is SpotLight -> when (name) {
                "distance" -> number({ target.distance }, { target.distance = it })
                "angle" -> number({ target.angle }, { target.angle = it })
                "penumbra" -> number({ target.penumbra }, { target.penumbra = it })
                "decay" -> number({ target.decay }, { target.decay = it })
                else -> null
            }
            is RectAreaLight -> when (name) {
                "width" -> number({ target.width }, { target.width = it })
                "height" -> number({ target.height }, { target.height = it })
                else -> null
            }
            else -> null
        }
    }

    private fun cameraProperty(target: Camera, name: String): AnimatedProperty? = when (target) {
        is PerspectiveCamera -> when (name) {
            "zoom" -> number({ target.zoom }, { target.zoom = it })
            "fov" -> number({ target.fov }, { target.fov = it })
            "aspect" -> number({ target.aspect }, { target.aspect = it })
            "near" -> number({ target.near }, { target.near = it })
            "far" -> number({ target.far }, { target.far = it })
            "focus" -> number({ target.focus }, { target.focus = it })
            "filmGauge" -> number({ target.filmGauge }, { target.filmGauge = it })
            "filmOffset" -> number({ target.filmOffset }, { target.filmOffset = it })
            else -> null
        }
        is OrthographicCamera -> when (name) {
            "zoom" -> number({ target.zoom }, { target.zoom = it })
            "left" -> number({ target.left }, { target.left = it })
            "right" -> number({ target.right }, { target.right = it })
            "top" -> number({ target.top }, { target.top = it })
            "bottom" -> number({ target.bottom }, { target.bottom = it })
            "near" -> number({ target.near }, { target.near = it })
            "far" -> number({ target.far }, { target.far = it })
            else -> null
        }
        else -> if (name == "zoom") number({ target.zoom }, { target.zoom = it }) else null
    }

    private fun materialProperty(target: Material, name: String): AnimatedProperty? = when (name) {
        "opacity" -> number({ target.opacity }, { target.opacity = it })
        "alphaTest" -> number({ target.alphaTest }, { target.alphaTest = it })
        "transparent" -> boolean({ target.transparent }, { target.transparent = it })
        "depthTest" -> boolean({ target.depthTest }, { target.depthTest = it })
        "depthWrite" -> boolean({ target.depthWrite }, { target.depthWrite = it })
        "wireframe" -> boolean({ target.wireframe }, { target.wireframe = it })
        "vertexColors" -> boolean({ target.vertexColors }, { target.vertexColors = it })
        else -> when (target) {
            is MeshBasicMaterial -> when (name) {
                "color" -> color(target.color)
                "reflectivity" -> number({ target.reflectivity }, { target.reflectivity = it })
                else -> null
            }
            is MeshLambertMaterial -> when (name) {
                "color" -> color(target.color)
                "emissive" -> color(target.emissive)
                "emissiveIntensity" -> number({ target.emissiveIntensity }, { target.emissiveIntensity = it })
                else -> null
            }
            is MeshPhongMaterial -> when (name) {
                "color" -> color(target.color)
                "emissive" -> color(target.emissive)
                "emissiveIntensity" -> number({ target.emissiveIntensity }, { target.emissiveIntensity = it })
                "specular" -> color(target.specular)
                "shininess" -> number({ target.shininess }, { target.shininess = it })
                else -> null
            }
            is MeshStandardMaterial -> when (name) {
                "color" -> color(target.color)
                "emissive" -> color(target.emissive)
                "emissiveIntensity" -> number({ target.emissiveIntensity }, { target.emissiveIntensity = it })
                "roughness" -> number({ target.roughness }, { target.roughness = it })
                "metalness" -> number({ target.metalness }, { target.metalness = it })
                "envMapIntensity" -> number({ target.envMapIntensity }, { target.envMapIntensity = it })
                else -> null
            }
            is MeshToonMaterial -> when (name) {
                "color" -> color(target.color)
                "emissive" -> color(target.emissive)
                "emissiveIntensity" -> number({ target.emissiveIntensity }, { target.emissiveIntensity = it })
                else -> null
            }
            is MeshMatcapMaterial -> if (name == "color") color(target.color) else null
            is ShadowMaterial -> if (name == "color") color(target.color) else null
            is LineBasicMaterial -> when (name) {
                "color" -> color(target.color)
                "linewidth" -> number({ target.linewidth }, { target.linewidth = it })
                else -> if (target is LineDashedMaterial) {
                    when (name) {
                        "scale" -> number({ target.scale }, { target.scale = it })
                        "dashSize" -> number({ target.dashSize }, { target.dashSize = it })
                        "gapSize" -> number({ target.gapSize }, { target.gapSize = it })
                        else -> null
                    }
                } else {
                    null
                }
            }
            is PointsMaterial -> when (name) {
                "color" -> color(target.color)
                "size" -> number({ target.size }, { target.size = it })
                else -> null
            }
            is SpriteMaterial -> when (name) {
                "color" -> color(target.color)
                "rotation" -> number({ target.rotation }, { target.rotation = it })
                else -> null
            }
            else -> null
        }
    }

    private fun textureProperty(target: Texture, name: String): AnimatedProperty? = when (name) {
        "offset" -> vector2(target.offset)
        "repeat" -> vector2(target.repeat)
        "center" -> vector2(target.center)
        "rotation" -> number({ target.rotation }, { target.rotation = it })
        else -> null
    }
}
