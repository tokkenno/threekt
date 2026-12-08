package com.aitorgf.threekt.render.gl

import com.aitorgf.threekt.render.gl.misc.GPUComputationRenderer
import com.aitorgf.threekt.render.gl.webgl.WebGL2Context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class GPUComputationRenderingTest {
    @Test
    fun textureDependenciesAlwaysReadThePreviousStep() {
        val context = WebGL2Context(js("document.createElement('canvas')"))
        val renderer = WebGLRenderer(context)
        val computation = GPUComputationRenderer(2, 2, renderer)
        val externalTarget = WebGLRenderTarget()
        try {
            val a = computation.addVariable("stateA",
                "void main() { gl_FragColor = texture2D(stateB, gl_FragCoord.xy / resolution) + 1.0; }",
                computation.createTexture().apply { data.fill(2f) })
            val b = computation.addVariable("stateB",
                "void main() { gl_FragColor = texture2D(stateA, gl_FragCoord.xy / resolution) + 2.0; }",
                computation.createTexture().apply { data.fill(7f) })
            computation.setVariableDependencies(a, arrayOf(b))
            computation.setVariableDependencies(b, arrayOf(a))
            renderer.setRenderTarget(externalTarget)
            computation.init()
            computation.compute()
            assertSame(externalTarget, renderer.getRenderTarget())
            val pixel = FloatArray(4)
            renderer.readRenderTargetPixels(computation.getCurrentRenderTarget(a), 0, 0, 1, 1, pixel)
            assertEquals(8f, pixel[0])
            renderer.readRenderTargetPixels(computation.getCurrentRenderTarget(b), 0, 0, 1, 1, pixel)
            assertEquals(4f, pixel[0])
            assertEquals(0, context.getError())
        } finally {
            computation.dispose()
            externalTarget.dispose()
            renderer.dispose()
        }
    }
}
