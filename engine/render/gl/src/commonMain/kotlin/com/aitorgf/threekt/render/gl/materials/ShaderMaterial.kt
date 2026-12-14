package com.aitorgf.threekt.render.gl.materials

import com.aitorgf.threekt.core.Uniforms
import com.aitorgf.threekt.core.UniformsGroup
import com.aitorgf.threekt.materials.Material
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/**
 * Draws with custom shaders and named [uniforms]. The renderer provides standard matrices, camera
 * uniforms, and the position, normal, UV and enabled vertex color attributes. Shader source is
 * supplied as constructor arguments in Threekt instead of a Three.js parameters object.
 *
 * Include `#include <tonemapping_fragment>` after writing the linear fragment color to
 * `gl_FragColor` to apply the renderer's tone mapping. The shader handles any output encoding.
 */
@JsExport
open class ShaderMaterial(
    var vertexShader: String = "void main() { gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }",
    var fragmentShader: String = "void main() { gl_FragColor = vec4(1.0, 0.0, 0.0, 1.0); }",
    val uniforms: Uniforms = Uniforms(),
) : Material() {
    /**
     * The renderer compiles with GLSL ES 3.00. When the value is null or [GLSLVersion.GLSL1], it also
     * provides the legacy fragment output. [RawShaderMaterial] uses this as its exact version prefix.
     */
    var glslVersion: GLSLVersion? = null

    /** Shared uniform blocks declared in the shader. */
    var uniformsGroups: Array<UniformsGroup> = emptyArray()

    /**
     * Requests `WEBGL_clip_cull_distance` for one clip distance. Threekt exposes this directly
     * instead of using the Three.js extensions object. The vertex shader must write clip distance zero
     * when `USE_CLIP_DISTANCE` is defined.
     */
    var clipCullDistance = false

    override fun serialize(): ObjectNode = super.serialize().append(
        ValueNode("clipCullDistance", clipCullDistance),
        ValueNode("vertexShader", vertexShader),
        ValueNode("fragmentShader", fragmentShader),
        glslVersion?.let { ValueNode("glslVersion", it.name) },
    )

    override fun deserialize(node: SerializedNode) {
        super.deserialize(node)
        val o = ObjectNode.of(node)
        clipCullDistance = o.read("clipCullDistance", clipCullDistance)
        vertexShader = o.read("vertexShader", vertexShader)
        fragmentShader = o.read("fragmentShader", fragmentShader)
        glslVersion = (o.value("glslVersion") as? String)?.let { name -> enumValues<GLSLVersion>().firstOrNull { it.name == name } }
    }
}
