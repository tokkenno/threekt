package com.aitorgf.threekt.materials

import com.aitorgf.threekt.core.EventDispatcher
import com.aitorgf.threekt.math.Plane
import com.aitorgf.threekt.math.Vector3
import com.aitorgf.threekt.serializers.ObjectNode
import com.aitorgf.threekt.serializers.Serializable
import com.aitorgf.threekt.serializers.SerializedNode
import com.aitorgf.threekt.serializers.ValueNode
import kotlin.js.JsExport

/** Settings shared by all materials that control face culling, blending, and depth testing. */
@JsExport
abstract class Material : EventDispatcher(), Serializable {
    /** Releases renderer resources. Using this object again recreates them. */
    fun dispose() = dispatchEvent("dispose")

    /** World-space clipping planes. The renderer clips their negative half-spaces. */
    var clippingPlanes: Array<Plane>? = null

    /** Clips only where all local planes exclude a fragment. Global planes still clip independently. */
    var clipIntersection: Boolean = false

    /** Unique number of this material, assigned in creation order. */
    val id: Int = nextId++

    /** Converts fragment alpha to multisample coverage on a multisampled target. */
    var alphaToCoverage = false

    /** Faces to render. Defaults to [Side.Front]. */
    var side = Side.Front

    /** Face side used to cast shadows. Null uses the opposite of [side] for depth shadow maps. */
    var shadowSide: Side? = null

    /** Whether local clipping planes also clip this material's shadow. */
    var clipShadows = false

    /**
     * Whether the material is blended with what is behind it. Transparent meshes are drawn after opaque
     * ones, from back to front.
     */
    var transparent = false

    /**
     * How fragments are combined with the colors behind them. [Blending.Normal] applies only when
     * [transparent] is set; the other modes always blend, as in Three.js.
     */
    var blending = Blending.Normal

    /** Equation for [Blending.Custom]. */
    var blendEquation = BlendEquation.Add

    /** Source multiplier for [Blending.Custom]. */
    var blendSrc = BlendFactor.SrcAlpha

    /** Destination multiplier for [Blending.Custom]. */
    var blendDst = BlendFactor.OneMinusSrcAlpha
        set(value) {
            require(value != BlendFactor.SrcAlphaSaturate)
            field = value
        }

    /**
     * Whether the shader output is premultiplied by its alpha. [Blending.Subtractive] and
     * [Blending.Multiply] require it.
     */
    var premultipliedAlpha = false

    /** Opacity in `[0, 1]`, used by built-in materials when [transparent] is set. */
    var opacity = 1.0

    /** Whether the renderer applies its tone mapping to this material's display color. */
    var toneMapped = true

    /** Draws the three edges of each mesh triangle instead of its face. */
    var wireframe = false

    /** Built-in materials discard fragments whose alpha is below this threshold. Zero disables the test. */
    var alphaTest = 0.0

    /** Whether fragments are discarded when they lie behind the depth buffer. */
    var depthTest = true

    /** Whether drawn fragments write their depth. */
    var depthWrite = true

    /**
     * Whether the geometry's `color` attribute tints each vertex. Colors are in the working color space; a
     * fourth component, when present, multiplies the opacity.
     */
    var vertexColors = false

    /**
     * Whether drawn fragments write their color. Turn it off, together with [renderOrder][com.aitorgf.threekt.core.Object3D.renderOrder],
     * to draw invisible objects that still write depth or stencil and so occlude or mask later objects.
     */
    var colorWrite = true

    /** Bit mask applied to stencil values written by this material. */
    var stencilWriteMask = 0xff

    /** Comparison that decides whether a fragment passes the stencil test. */
    var stencilFunc = StencilFunc.Always

    /** Reference value compared by [stencilFunc] and written by [StencilOp.Replace]. */
    var stencilRef = 0

    /** Bit mask applied to [stencilRef] and the stored value before [stencilFunc] compares them. */
    var stencilFuncMask = 0xff

    /** Stencil update when the stencil test fails. */
    var stencilFail = StencilOp.Keep

    /** Stencil update when the stencil test passes but the depth test fails. */
    var stencilZFail = StencilOp.Keep

    /** Stencil update when both the stencil and the depth tests pass. */
    var stencilZPass = StencilOp.Keep

    /**
     * Whether this material tests and updates the stencil buffer with the stencil settings above. The
     * drawing buffer or render target needs a stencil buffer, for example `WebGL2Context(canvas, stencil = true)`;
     * without one the test always passes.
     */
    var stencilWrite = false

    /**
     * Whether filled polygons shift their depth by [polygonOffsetFactor] and [polygonOffsetUnits], as the
     * WebGL `polygonOffset`, to resolve z-fighting with coplanar geometry.
     */
    var polygonOffset = false

    /** Depth offset scaled by the polygon's depth slope. Negative values move it towards the camera. */
    var polygonOffsetFactor = 0.0

    /** Constant depth offset in units of the smallest resolvable depth difference. */
    var polygonOffsetUnits = 0.0

    private companion object {
        var nextId = 0
    }

    override fun serialize(): ObjectNode = ObjectNode(
        this::class.simpleName ?: "Material",
        listOfNotNull(
            ValueNode("side", side.name),
            shadowSide?.let { ValueNode("shadowSide", it.name) },
            ValueNode("vertexColors", vertexColors),
            ValueNode("opacity", opacity),
            ValueNode("toneMapped", toneMapped),
            ValueNode("transparent", transparent),
            ValueNode("blending", blending.name),
            ValueNode("blendEquation", blendEquation.name),
            ValueNode("blendSrc", blendSrc.name),
            ValueNode("blendDst", blendDst.name),
            ValueNode("premultipliedAlpha", premultipliedAlpha),
            ValueNode("depthTest", depthTest),
            ValueNode("depthWrite", depthWrite),
            ValueNode("colorWrite", colorWrite),
            ValueNode("alphaTest", alphaTest),
            ValueNode("alphaToCoverage", alphaToCoverage),
            ValueNode("wireframe", wireframe),
            ValueNode("clipIntersection", clipIntersection),
            ValueNode("clipShadows", clipShadows),
            ValueNode("stencilWrite", stencilWrite),
            ValueNode("stencilWriteMask", stencilWriteMask),
            ValueNode("stencilFunc", stencilFunc.name),
            ValueNode("stencilRef", stencilRef),
            ValueNode("stencilFuncMask", stencilFuncMask),
            ValueNode("stencilFail", stencilFail.name),
            ValueNode("stencilZFail", stencilZFail.name),
            ValueNode("stencilZPass", stencilZPass.name),
            ValueNode("polygonOffset", polygonOffset),
            ValueNode("polygonOffsetFactor", polygonOffsetFactor),
            ValueNode("polygonOffsetUnits", polygonOffsetUnits),
            clippingPlanes?.let { planes ->
                ValueNode("clippingPlanes", planes.flatMap { listOf(it.normal.x, it.normal.y, it.normal.z, it.constant) }.toDoubleArray())
            },
        ),
    )

    override fun deserialize(node: SerializedNode) {
        val o = ObjectNode.of(node)
        side = o.enum("side", side)
        shadowSide = (o.value("shadowSide") as? String)?.let { name -> enumValues<Side>().firstOrNull { it.name == name } }
        vertexColors = o.read("vertexColors", vertexColors)
        opacity = o.read("opacity", opacity)
        toneMapped = o.read("toneMapped", toneMapped)
        transparent = o.read("transparent", transparent)
        blending = o.enum("blending", blending)
        blendEquation = o.enum("blendEquation", blendEquation)
        blendSrc = o.enum("blendSrc", blendSrc)
        blendDst = o.enum("blendDst", blendDst)
        premultipliedAlpha = o.read("premultipliedAlpha", premultipliedAlpha)
        depthTest = o.read("depthTest", depthTest)
        depthWrite = o.read("depthWrite", depthWrite)
        colorWrite = o.read("colorWrite", colorWrite)
        alphaTest = o.read("alphaTest", alphaTest)
        alphaToCoverage = o.read("alphaToCoverage", alphaToCoverage)
        wireframe = o.read("wireframe", wireframe)
        clipIntersection = o.read("clipIntersection", clipIntersection)
        clipShadows = o.read("clipShadows", clipShadows)
        stencilWrite = o.read("stencilWrite", stencilWrite)
        stencilWriteMask = o.read("stencilWriteMask", stencilWriteMask)
        stencilFunc = o.enum("stencilFunc", stencilFunc)
        stencilRef = o.read("stencilRef", stencilRef)
        stencilFuncMask = o.read("stencilFuncMask", stencilFuncMask)
        stencilFail = o.enum("stencilFail", stencilFail)
        stencilZFail = o.enum("stencilZFail", stencilZFail)
        stencilZPass = o.enum("stencilZPass", stencilZPass)
        polygonOffset = o.read("polygonOffset", polygonOffset)
        polygonOffsetFactor = o.read("polygonOffsetFactor", polygonOffsetFactor)
        polygonOffsetUnits = o.read("polygonOffsetUnits", polygonOffsetUnits)
        clippingPlanes = o.doubles("clippingPlanes")?.let { p ->
            Array(p.size / 4) { Plane(Vector3(p[4 * it], p[4 * it + 1], p[4 * it + 2]), p[4 * it + 3]) }
        }
    }
}
