package com.aitorgf.threekt.examples

import com.aitorgf.threekt.renderers.Renderer

/**
 * The part of `WebGLRenderer` and `VulkanRenderer` that examples for both backends use: [render], [dispose]
 * and [setSize], which the core [Renderer] interface leaves out.
 */
class ExampleRenderer(private val renderer: Renderer, private val resize: (Int, Int, Double) -> Unit) : Renderer by renderer {
    /** Resizes the drawing buffer to [width] × [height] logical pixels shown at [pixelRatio]. */
    fun setSize(width: Int, height: Int, pixelRatio: Double) = resize(width, height, pixelRatio)
}
