package com.aitorgf.threekt.render.gl.webgl

import kotlin.js.JsExport

/**
 * The subset of the WebGL2 API that the renderer uses, implemented by each platform: `WebGL2Context` in
 * the browser and `GLES30Context` on the JVM. Methods keep their WebGL2 names and enumeration values
 * from [GL]; they differ only where WebGL2 is untyped. Object handles are opaque values created by the
 * same context, and null stands for "no object". Parameters that WebGL2 reports as booleans, such as
 * [GL.COMPILE_STATUS], are reported as `1` or `0`.
 */
@JsExport
interface GLContext {
    /** Width of the drawing buffer in pixels. */
    val drawingBufferWidth: Int
    /** Height of the drawing buffer in pixels. */
    val drawingBufferHeight: Int

    /** Requests a drawing buffer of [width] × [height] pixels, for example by resizing a canvas. */
    fun resizeDrawingBuffer(width: Int, height: Int)

    /** Enables extension [name], such as `EXT_texture_filter_anisotropic`. Returns whether it is available. */
    val supportsCoreEtc2: Boolean get() = false
    fun hasExtension(name: String): Boolean

    fun getError(): Int
    fun getParameterInt(pname: Int): Int
    fun getParameterFloat(pname: Int): Double
    /** Copies an integer-vector parameter, such as [GL.VIEWPORT], into [target] and returns it. */
    fun getParameterInts(pname: Int, target: IntArray): IntArray
    /** Returns the object bound for a binding parameter, such as [GL.DRAW_FRAMEBUFFER_BINDING]. */
    fun getParameterHandle(pname: Int): Any?

    fun enable(cap: Int)
    fun disable(cap: Int)
    fun viewport(x: Int, y: Int, width: Int, height: Int)
    fun scissor(x: Int, y: Int, width: Int, height: Int)
    fun clearColor(red: Double, green: Double, blue: Double, alpha: Double)
    /** Copies matching color and depth attachments between the read and draw framebuffers. */
    fun blitFramebuffer(width: Int, height: Int, mask: Int)
    fun clearDepth(depth: Double)
    fun clear(mask: Int)
    fun depthFunc(func: Int)
    fun depthMask(flag: Boolean)
    /** Sets which color components draws and clears may write. */
    fun colorMask(red: Boolean, green: Boolean, blue: Boolean, alpha: Boolean)
    fun cullFace(mode: Int)
    fun frontFace(mode: Int)
    fun blendEquation(mode: Int)
    fun blendFunc(sfactor: Int, dfactor: Int)
    fun blendFuncSeparate(srcRGB: Int, dstRGB: Int, srcAlpha: Int, dstAlpha: Int)
    fun lineWidth(width: Double)
    /** Sets the stencil test comparison for front and back faces. */
    fun stencilFunc(func: Int, ref: Int, mask: Int)
    /** Sets the stencil updates for front and back faces. */
    fun stencilOp(fail: Int, zfail: Int, zpass: Int)
    /** Sets the bits of the stencil buffer that draws and clears may write. */
    fun stencilMask(mask: Int)
    /** Sets the value that [clear] writes with [GL.STENCIL_BUFFER_BIT]. */
    fun clearStencil(s: Int)
    /** Sets the depth offset applied while [GL.POLYGON_OFFSET_FILL] is enabled. */
    fun polygonOffset(factor: Double, units: Double)

    fun createBuffer(): Any
    fun deleteBuffer(buffer: Any?)
    fun bindBuffer(target: Int, buffer: Any?)
    /** Uploads 32-bit floats, as `bufferData` with a `Float32Array`. */
    fun bufferFloatData(target: Int, data: FloatArray, usage: Int)
    /** Uploads bytes, as `bufferData` with a `Uint8Array` over the same bytes. */
    fun bufferByteData(target: Int, data: ByteArray, usage: Int)
    /** Uploads 16-bit integers, as `bufferData` with an `Int16Array`. */
    fun bufferShortData(target: Int, data: ShortArray, usage: Int)
    /** Uploads 32-bit integers, as `bufferData` with an `Int32Array`. */
    fun bufferIntData(target: Int, data: IntArray, usage: Int)
    /**
     * Replaces the contents of the bound buffer from byte [offset] with [length] 32-bit floats of [data]
     * starting at element [srcOffset], as the WebGL 2 `bufferSubData`.
     */
    fun bufferFloatSubData(target: Int, offset: Int, data: FloatArray, srcOffset: Int, length: Int)
    /** Replaces the contents of the bound buffer with 16-bit integers, as [bufferFloatSubData] does with floats. */
    fun bufferShortSubData(target: Int, offset: Int, data: ShortArray, srcOffset: Int, length: Int)
    /** Replaces the contents of the bound buffer with 32-bit integers, as [bufferFloatSubData] does with floats. */
    fun bufferIntSubData(target: Int, offset: Int, data: IntArray, srcOffset: Int, length: Int)
    /** Replaces the contents of the bound buffer with bytes, as [bufferFloatSubData] does with floats. */
    fun bufferByteSubData(target: Int, offset: Int, data: ByteArray, srcOffset: Int, length: Int)

    fun enableVertexAttribArray(index: Int)
    fun disableVertexAttribArray(index: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun vertexAttribIPointer(index: Int, size: Int, type: Int, stride: Int, offset: Int)
    fun drawArrays(mode: Int, first: Int, count: Int)
    fun drawElements(mode: Int, count: Int, type: Int, offset: Int)
    /** Sets how many instances share each value of the attribute at [index]; zero advances it per vertex. */
    fun vertexAttribDivisor(index: Int, divisor: Int)
    fun drawArraysInstanced(mode: Int, first: Int, count: Int, instanceCount: Int)
    fun drawElementsInstanced(mode: Int, count: Int, type: Int, offset: Int, instanceCount: Int)

    /**
     * Draws the first [drawCount] ranges of [firsts] and [counts] in one call, as
     * `WEBGL_multi_draw.multiDrawArraysWEBGL`, with `gl_DrawID` set to the range's position. Call it only when
     * `hasExtension("WEBGL_multi_draw")` returns true.
     */
    fun multiDrawArrays(mode: Int, firsts: IntArray, counts: IntArray, drawCount: Int)

    /**
     * Draws the first [drawCount] index ranges of [counts], starting at the byte [offsets], in one call, as
     * `WEBGL_multi_draw.multiDrawElementsWEBGL`. Call it only when `hasExtension("WEBGL_multi_draw")` returns
     * true.
     */
    fun multiDrawElements(mode: Int, counts: IntArray, type: Int, offsets: IntArray, drawCount: Int)

    fun createShader(type: Int): Any
    fun shaderSource(shader: Any, source: String)
    fun compileShader(shader: Any)
    fun getShaderParameter(shader: Any, pname: Int): Int
    fun getShaderInfoLog(shader: Any): String
    fun deleteShader(shader: Any?)
    fun createProgram(): Any
    fun attachShader(program: Any, shader: Any)
    fun linkProgram(program: Any)
    fun getProgramParameter(program: Any, pname: Int): Int
    fun getProgramInfoLog(program: Any): String
    fun useProgram(program: Any?)
    fun deleteProgram(program: Any?)
    fun getActiveAttrib(program: Any, index: Int): GLActiveInfo
    fun getActiveUniform(program: Any, index: Int): GLActiveInfo
    /** Returns the attribute location, or `-1` when the program has no such active attribute. */
    fun getAttribLocation(program: Any, name: String): Int
    /** Returns the uniform location, or null when the program has no such active uniform. */
    fun getUniformLocation(program: Any, name: String): Any?
    fun getUniformBlockIndex(program: Any, name: String): Int = -1
    fun uniformBlockBinding(program: Any, blockIndex: Int, binding: Int) = Unit
    fun bindBufferBase(target: Int, binding: Int, buffer: Any) = Unit


    fun uniform1f(location: Any?, x: Double)
    fun uniform1fv(location: Any?, value: FloatArray)
    fun uniform1i(location: Any?, x: Int)
    fun uniform1iv(location: Any?, value: IntArray)
    fun uniform1ui(location: Any?, x: Int)
    fun uniform2f(location: Any?, x: Double, y: Double)
    fun uniform2i(location: Any?, x: Int, y: Int)
    fun uniform3fv(location: Any?, value: FloatArray)
    fun uniform3f(location: Any?, x: Double, y: Double, z: Double)
    fun uniform4f(location: Any?, x: Double, y: Double, z: Double, w: Double)
    fun uniform4fv(location: Any?, value: FloatArray)
    fun uniformMatrix3fv(location: Any?, transpose: Boolean, value: FloatArray)
    fun uniformMatrix4fv(location: Any?, transpose: Boolean, value: FloatArray)

    fun createTexture(): Any
    fun deleteTexture(texture: Any?)
    fun bindTexture(target: Int, texture: Any?)
    fun activeTexture(texture: Int)
    fun texParameteri(target: Int, pname: Int, param: Int)
    fun texParameterf(target: Int, pname: Int, param: Double)
    fun texStorage2D(target: Int, levels: Int, internalformat: Int, width: Int, height: Int)
    fun texStorage3D(target: Int, levels: Int, internalformat: Int, width: Int, height: Int, depth: Int) = Unit
    /**
     * Uploads a platform image, such as an `HTMLImageElement` or canvas in the browser. [flipY] replaces
     * WebGL's `UNPACK_FLIP_Y_WEBGL` state and flips only this upload. Throws
     * [UnsupportedOperationException] if the platform cannot read [source].
     */
    fun texImage2D(target: Int, level: Int, internalformat: Int, format: Int, type: Int, source: Any, flipY: Boolean)
    /** Uploads 32-bit float texels to a 3D or array texture, as `texImage3D` with a `Float32Array`. */
    fun texImage3DBytes(internalFormat: Int, width: Int, height: Int, depth: Int, format: Int, data: ByteArray)
    fun texSubImage3DBytes(x: Int, y: Int, z: Int, width: Int, height: Int, depth: Int, format: Int, data: ByteArray)
    fun compressedTexImage3D(format: Int, width: Int, height: Int, depth: Int, data: ByteArray)
    fun compressedTexSubImage3D(format: Int, width: Int, height: Int, layer: Int, data: ByteArray)
    fun texImage3D(
        target: Int, level: Int, internalformat: Int, width: Int, height: Int, depth: Int, border: Int,
        format: Int, type: Int, data: FloatArray,
    )
    /**
     * Uploads tightly packed unsigned bytes in [format] to level zero of the bound 2D texture, with an unpack
     * alignment of one. The typed variants below do the same for the other array types.
     */
    fun texImage2DMipBytes(level: Int, internalformat: Int, width: Int, height: Int, format: Int, data: ByteArray)
    fun compressedTexImage2D(level: Int, format: Int, width: Int, height: Int, data: ByteArray)
    fun texImage2DBytes(internalformat: Int, width: Int, height: Int, format: Int, data: ByteArray)
    /** Uploads 16-bit texels of [type] `HALF_FLOAT` or `UNSIGNED_SHORT`, keeping their bits. */
    fun texImage2DShorts(internalformat: Int, width: Int, height: Int, format: Int, type: Int, data: ShortArray)
    /** Uploads 32-bit integer texels of [type] `INT` or `UNSIGNED_INT`, keeping their bits. */
    fun texImage2DInts(internalformat: Int, width: Int, height: Int, format: Int, type: Int, data: IntArray)
    /** Uploads 32-bit float texels. */
    fun texImage2DFloats(internalformat: Int, width: Int, height: Int, format: Int, data: FloatArray)
    /** Replaces a region of level zero of the bound 2D texture with unsigned bytes, as [texImage2DBytes]. */
    fun texSubImage2DBytes(x: Int, y: Int, width: Int, height: Int, format: Int, data: ByteArray)
    /** Replaces a region with 16-bit texels, as [texImage2DShorts]. */
    fun texSubImage2DShorts(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: ShortArray)
    /** Replaces a region with 32-bit integer texels, as [texImage2DInts]. */
    fun texSubImage2DInts(x: Int, y: Int, width: Int, height: Int, format: Int, type: Int, data: IntArray)
    /** Replaces a region with 32-bit float texels. */
    fun texSubImage2DFloats(x: Int, y: Int, width: Int, height: Int, format: Int, data: FloatArray)
    fun copyTexSubImage2D(x: Int, y: Int, width: Int, height: Int)
    fun readPixelsFloat(x: Int, y: Int, width: Int, height: Int, target: FloatArray)
    fun generateMipmap(target: Int)

    fun createFramebuffer(): Any
    fun deleteFramebuffer(framebuffer: Any?)
    fun bindFramebuffer(target: Int, framebuffer: Any?)
    fun framebufferTexture2D(target: Int, attachment: Int, textarget: Int, texture: Any?, level: Int)
    fun framebufferTextureLayer(target: Int, attachment: Int, texture: Any, level: Int, layer: Int) = Unit
    fun framebufferRenderbuffer(target: Int, attachment: Int, renderbuffertarget: Int, renderbuffer: Any?)
    fun checkFramebufferStatus(target: Int): Int
    fun createRenderbuffer(): Any
    fun deleteRenderbuffer(renderbuffer: Any?)
    fun bindRenderbuffer(target: Int, renderbuffer: Any?)
    fun drawBuffers(buffers: IntArray)
    fun readBuffer(buffer: Int)
    fun renderbufferStorageMultisample(target: Int, samples: Int, internalformat: Int, width: Int, height: Int)
    fun renderbufferStorage(target: Int, internalformat: Int, width: Int, height: Int)
}
