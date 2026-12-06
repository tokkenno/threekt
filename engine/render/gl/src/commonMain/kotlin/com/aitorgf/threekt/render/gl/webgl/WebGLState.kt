package com.aitorgf.threekt.render.gl.webgl

import com.aitorgf.threekt.materials.Material

/**
 * Caches the color mask, stencil and polygon-offset state of a [GLContext], as the matching parts of
 * Three.js `WebGLState` do, so that per-draw material state only reaches the context when it changes.
 *
 * Deviation: Three.js `WebGLState` also caches capabilities, the color clear value, the depth buffer,
 * blending, culling, bindings and the viewport. Threekt's renderer still applies those directly, so this
 * class holds only the color mask of [colorBuffer], [stencilBuffer] and the polygon offset. Capabilities
 * are enabled and disabled without caching, because other renderer passes save and restore them through
 * the context.
 */
internal class WebGLState(private val gl: GLContext) {
    /** Color write mask, as the mask part of Three.js `ColorBuffer`. */
    inner class ColorBuffer {
        private var locked = false
        private var currentColorMask: Boolean? = null

        /** Enables or disables writes to all color components, unless the buffer is locked. */
        fun setMask(colorMask: Boolean) {
            if (currentColorMask != colorMask && !locked) {
                gl.colorMask(colorMask, colorMask, colorMask, colorMask)
                currentColorMask = colorMask
            }
        }

        /** Prevents [setMask] from changing the state. */
        fun setLocked(lock: Boolean) {
            locked = lock
        }

        /** Forgets the cached mask, so the next call reaches the context. */
        fun reset() {
            locked = false
            currentColorMask = null
        }
    }

    val colorBuffer = ColorBuffer()

    /** Stencil test, write mask, comparison, operations and clear value, as Three.js `StencilBuffer`. */
    inner class StencilBuffer {
        private var locked = false
        private var currentStencilMask: Int? = null
        private var currentStencilFunc: Int? = null
        private var currentStencilRef: Int? = null
        private var currentStencilFuncMask: Int? = null
        private var currentStencilFail: Int? = null
        private var currentStencilZFail: Int? = null
        private var currentStencilZPass: Int? = null
        private var currentStencilClear: Int? = null

        /** Enables the stencil test unless the buffer is locked. */
        fun setTest(stencilTest: Boolean) {
            if (locked) return
            if (stencilTest) gl.enable(GL.STENCIL_TEST) else gl.disable(GL.STENCIL_TEST)
        }

        /** Sets the bits that draws and clears may write, unless the buffer is locked. */
        fun setMask(stencilMask: Int) {
            if (currentStencilMask != stencilMask && !locked) {
                gl.stencilMask(stencilMask)
                currentStencilMask = stencilMask
            }
        }

        fun setFunc(stencilFunc: Int, stencilRef: Int, stencilMask: Int) {
            if (currentStencilFunc != stencilFunc || currentStencilRef != stencilRef || currentStencilFuncMask != stencilMask) {
                gl.stencilFunc(stencilFunc, stencilRef, stencilMask)
                currentStencilFunc = stencilFunc
                currentStencilRef = stencilRef
                currentStencilFuncMask = stencilMask
            }
        }

        fun setOp(stencilFail: Int, stencilZFail: Int, stencilZPass: Int) {
            if (currentStencilFail != stencilFail || currentStencilZFail != stencilZFail || currentStencilZPass != stencilZPass) {
                gl.stencilOp(stencilFail, stencilZFail, stencilZPass)
                currentStencilFail = stencilFail
                currentStencilZFail = stencilZFail
                currentStencilZPass = stencilZPass
            }
        }

        /** Prevents [setTest] and [setMask] from changing the state, for example while a pass owns it. */
        fun setLocked(lock: Boolean) {
            locked = lock
        }

        /** Sets the value that clearing the stencil buffer writes. */
        fun setClear(stencil: Int) {
            if (currentStencilClear != stencil) {
                gl.clearStencil(stencil)
                currentStencilClear = stencil
            }
        }

        /** Forgets the cached values, so the next calls reach the context. */
        fun reset() {
            locked = false
            currentStencilMask = null
            currentStencilFunc = null
            currentStencilRef = null
            currentStencilFuncMask = null
            currentStencilFail = null
            currentStencilZFail = null
            currentStencilZPass = null
            currentStencilClear = null
        }
    }

    val stencilBuffer = StencilBuffer()

    private var currentPolygonOffsetFactor: Double? = null
    private var currentPolygonOffsetUnits: Double? = null
    private var currentPolygonOffsetReversed: Boolean? = null

    /**
     * Applies the color mask, stencil and polygon-offset settings of [material], as the corresponding part
     * of Three.js `WebGLState.setMaterial`. [reversedDepth] negates the polygon offset for a reversed depth
     * buffer.
     */
    fun setMaterial(material: Material, reversedDepth: Boolean) {
        colorBuffer.setMask(material.colorWrite)
        val stencilWrite = material.stencilWrite
        stencilBuffer.setTest(stencilWrite)
        if (stencilWrite) {
            stencilBuffer.setMask(material.stencilWriteMask)
            stencilBuffer.setFunc(WebGLUtils.convert(material.stencilFunc), material.stencilRef, material.stencilFuncMask)
            stencilBuffer.setOp(
                WebGLUtils.convert(material.stencilFail),
                WebGLUtils.convert(material.stencilZFail),
                WebGLUtils.convert(material.stencilZPass),
            )
        }
        setPolygonOffset(material.polygonOffset, material.polygonOffsetFactor, material.polygonOffsetUnits, reversedDepth)
    }

    /**
     * Enables [GL.POLYGON_OFFSET_FILL] with [factor] and [units], or disables it. Deviation: Three.js reads the
     * reversed-depth flag from its depth buffer state; Threekt passes it as [reversedDepth].
     */
    fun setPolygonOffset(polygonOffset: Boolean, factor: Double, units: Double, reversedDepth: Boolean = false) {
        if (polygonOffset) {
            gl.enable(GL.POLYGON_OFFSET_FILL)
            if (currentPolygonOffsetFactor != factor || currentPolygonOffsetUnits != units ||
                currentPolygonOffsetReversed != reversedDepth
            ) {
                currentPolygonOffsetFactor = factor
                currentPolygonOffsetUnits = units
                currentPolygonOffsetReversed = reversedDepth
                if (reversedDepth) gl.polygonOffset(-factor, -units) else gl.polygonOffset(factor, units)
            }
        } else {
            gl.disable(GL.POLYGON_OFFSET_FILL)
        }
    }

    /**
     * Enables color writes, disables the stencil test and polygon offset and forgets the cached values, as
     * Three.js `reset()`.
     */
    fun reset() {
        gl.colorMask(true, true, true, true)
        gl.disable(GL.STENCIL_TEST)
        gl.disable(GL.POLYGON_OFFSET_FILL)
        gl.stencilMask(-1)
        gl.stencilFunc(GL.ALWAYS, 0, -1)
        gl.stencilOp(GL.KEEP, GL.KEEP, GL.KEEP)
        gl.clearStencil(0)
        gl.polygonOffset(0.0, 0.0)
        colorBuffer.reset()
        stencilBuffer.reset()
        currentPolygonOffsetFactor = null
        currentPolygonOffsetUnits = null
        currentPolygonOffsetReversed = null
    }
}
