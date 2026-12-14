package com.aitorgf.threekt.examples

/** Examples available in the JVM app, in menu order. Add new ports here. */
object Examples {
    private val gl = setOf(RendererBackend.OpenGLES)
    private val allBackends = RendererBackend.entries.toSet()

    val all = listOf(
        ExampleEntry("webgl_buffergeometry_rawshader", "Geometría con shader propio", gl) { context, _ ->
            WebglBuffergeometryRawshader((context as ExampleContext.Gl).context)
        },
        ExampleEntry("webgl_buffergeometry", "Triángulos con iluminación Phong", allBackends) { context, _ -> WebglBuffergeometry(context) },
        ExampleEntry("webgl_loader_obj", "Carga de un modelo Wavefront OBJ", allBackends, ::webgl_loader_obj),
        ExampleEntry("webgl_interactive_voxelpainter", "Editor de vóxeles", allBackends, ::webgl_interactive_voxelpainter),
    )

    /** Returns the example with the upstream [id], or null when it has not been ported to the JVM. */
    fun find(id: String): ExampleEntry? = all.firstOrNull { it.id == id }
}
