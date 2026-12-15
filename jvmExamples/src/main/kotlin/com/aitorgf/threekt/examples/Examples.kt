package com.aitorgf.threekt.examples

import com.aitorgf.threekt.examples.benchmark.BenchmarkSceneExample
import com.aitorgf.threekt.examples.benchmark.BenchmarkSuite
import com.aitorgf.threekt.examples.benchmark.CityBenchmark
import com.aitorgf.threekt.examples.benchmark.ParticlesBenchmark
import com.aitorgf.threekt.examples.benchmark.PbrBenchmark
import com.aitorgf.threekt.examples.benchmark.SceneGraphBenchmark
import com.aitorgf.threekt.examples.benchmark.ShadowsBenchmark

/** Examples available in the JVM app, in menu order. Add new ports here. */
object Examples {
    private val gl = setOf(RendererBackend.OpenGLES)
    private val allBackends = RendererBackend.entries.toSet()

    val all = listOf(
        ExampleEntry("webgl_buffergeometry_rawshader", "Geometría con shader propio", gl) { context, _ ->
            WebglBuffergeometryRawshader((context as ExampleContext.Gl).context)
        },
        ExampleEntry("webgl_buffergeometry", "Triángulos con iluminación Phong", allBackends) { context, _ -> WebglBuffergeometry(context) },
        ExampleEntry("webgl_loader_obj", "Carga de un modelo Wavefront OBJ", allBackends, create = ::webgl_loader_obj),
        ExampleEntry("webgl_interactive_voxelpainter", "Editor de vóxeles", allBackends, create = ::webgl_interactive_voxelpainter),
        ExampleEntry("benchmark", "Benchmark: las 5 pruebas en serie con informe", allBackends, benchmark = true) { context, _ ->
            BenchmarkSuite(context)
        },
        ExampleEntry("benchmark_city", "Benchmark 1: ciudad instanciada", allBackends) { context, _ ->
            BenchmarkSceneExample(context, CityBenchmark())
        },
        ExampleEntry("benchmark_shadows", "Benchmark 2: sombras y luces", allBackends) { context, _ ->
            BenchmarkSceneExample(context, ShadowsBenchmark())
        },
        ExampleEntry("benchmark_pbr", "Benchmark 3: PBR, entorno y render a textura", allBackends) { context, _ ->
            BenchmarkSceneExample(context, PbrBenchmark())
        },
        ExampleEntry("benchmark_particles", "Benchmark 4: partículas y líneas dinámicas", allBackends) { context, _ ->
            BenchmarkSceneExample(context, ParticlesBenchmark())
        },
        ExampleEntry("benchmark_scene_graph", "Benchmark 5: grafo de escena, animación y raycasting", allBackends) { context, _ ->
            BenchmarkSceneExample(context, SceneGraphBenchmark())
        },
    )

    /** Returns the example with the upstream [id], or null when it has not been ported to the JVM. */
    fun find(id: String): ExampleEntry? = all.firstOrNull { it.id == id }
}
