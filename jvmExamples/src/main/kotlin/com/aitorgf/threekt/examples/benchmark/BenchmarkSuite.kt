package com.aitorgf.threekt.examples.benchmark

import com.aitorgf.threekt.examples.Example
import com.aitorgf.threekt.examples.ExampleContext
import org.lwjgl.glfw.GLFW
import java.awt.Desktop
import java.io.File
import java.time.Instant
import java.util.Locale
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Runs the five benchmark scenes one after another and writes a report. Each [render] call waits for the GPU to
 * finish the previous frame, so a frame time spans the scene update, the draw calls, the presentation and the
 * GPU work. Scenes advance by [BenchmarkSettings.TIME_STEP] per frame, so all devices draw the same frames.
 *
 * When the suite finishes, it writes `<report>.html` and `<report>.json`, where `<report>` is the system property
 * `threekt.benchmark.report` or a name with the renderer and date in the working directory, and opens the
 * report in the browser unless it runs headless.
 */
class BenchmarkSuite(context: ExampleContext) : Example {
    private val graphics = BenchmarkGraphics.create(context)
    private val headless = System.getProperty("java.awt.headless") == "true"
    private val results = mutableListOf<BenchmarkTestResult>()
    private var nextScene = 0
    private var current: BenchmarkScene? = null
    private var setupMilliseconds = 0.0
    private var frame = 0
    private var warmupStart = 0L
    private val frameTimes = ArrayList<Double>(BenchmarkSettings.MEASURED_FRAMES)
    private var measuring = false
    private var renderStart = 0L
    private var width = BenchmarkSettings.WIDTH
    private var height = BenchmarkSettings.HEIGHT

    override var finished = false
        private set

    override fun resize(width: Int, height: Int, pixelRatio: Double) {
        graphics.setSize(width, height, pixelRatio)
        this.width = (width * pixelRatio).toInt()
        this.height = (height * pixelRatio).toInt()
        current?.resize(width, height)
    }

    override fun render(seconds: Double) {
        if (finished) return
        graphics.sync()
        val now = System.nanoTime()
        if (measuring) frameTimes.add((now - renderStart) / 1e6)

        val scene = current ?: startNext() ?: return finish()
        val measured = frameTimes.size
        val measuredSeconds = frameTimes.sum() / 1000.0
        if (measured >= BenchmarkSettings.MEASURED_FRAMES || (measured > 0 && measuredSeconds >= BenchmarkSettings.MAX_MEASURED_SECONDS)) {
            endCurrent(scene, measured >= BenchmarkSettings.MEASURED_FRAMES)
            return render(seconds)
        }
        measuring = frame >= BenchmarkSettings.WARMUP_FRAMES ||
            (frame > 0 && (now - warmupStart) / 1e9 >= BenchmarkSettings.MAX_WARMUP_SECONDS)
        renderStart = System.nanoTime()
        scene.update(frame * BenchmarkSettings.TIME_STEP)
        scene.render(graphics)
        frame++
    }

    private fun startNext(): BenchmarkScene? {
        val (_, factory) = BenchmarkScene.factories.getOrNull(nextScene++) ?: return null
        val start = System.nanoTime()
        val scene = factory()
        scene.setup(graphics)
        scene.resize(width, height)
        setupMilliseconds = (System.nanoTime() - start) / 1e6
        println("Benchmark ${nextScene}/${BenchmarkScene.factories.size}: ${scene.title}…")
        current = scene
        frame = 0
        measuring = false
        frameTimes.clear()
        warmupStart = System.nanoTime()
        return scene
    }

    private fun endCurrent(scene: BenchmarkScene, complete: Boolean) {
        val result = BenchmarkTestResult(scene.id, scene.title, setupMilliseconds, frameTimes.toDoubleArray(), complete)
        results.add(result)
        println("  %.1f fps, %d points".format(Locale.ROOT, result.fps, result.score))
        scene.dispose()
        graphics.setShadows(false)
        current = null
        measuring = false
        frameTimes.clear()
    }

    private fun finish() {
        finished = true
        val now = Instant.now()
        val result = BenchmarkResult(
            DateTimeFormatter.ISO_INSTANT.format(now),
            BenchmarkPlatform(
                platform = "jvm",
                renderer = graphics.backend.title,
                mode = if (headless) "headless" else "window",
                width = width,
                height = height,
                os = BenchmarkSystem.os(),
                runtime = "Java ${System.getProperty("java.version")} (${System.getProperty("java.vm.name")})",
                cpu = BenchmarkSystem.cpu(),
                memory = BenchmarkSystem.memory(),
                gpu = graphics.gpu,
                display = if (headless) null else primaryDisplay(),
            ),
            results,
        )
        println("Benchmark score: ${result.score}")
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC).format(now)
        val base = System.getProperty("threekt.benchmark.report")?.removeSuffix(".html")
            ?: "threekt-benchmark-${graphics.backend.id}-$stamp"
        val html = File("$base.html").absoluteFile
        html.parentFile?.mkdirs()
        html.writeText(result.toHtml())
        File("$base.json").writeText(result.toJson())
        println("Report: $html")
        if (!headless && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            // AWT can block the thread that owns GLFW, so the browser opens from another thread.
            Thread { runCatching { Desktop.getDesktop().browse(html.toURI()) } }.start()
        }
    }

    /** The primary monitor, through GLFW, which the window owns on this thread. */
    private fun primaryDisplay(): BenchmarkDisplay? = runCatching {
        val monitor = GLFW.glfwGetPrimaryMonitor()
        val mode = GLFW.glfwGetVideoMode(monitor) ?: return null
        val scale = FloatArray(1)
        GLFW.glfwGetMonitorContentScale(monitor, scale, FloatArray(1))
        BenchmarkDisplay(mode.width(), mode.height(), scale[0].toDouble(), mode.refreshRate())
    }.getOrNull()

    override fun dispose() {
        current?.dispose()
        current = null
        graphics.dispose()
    }
}

/** Shows one benchmark scene as an ordinary example, animated with the wall clock instead of a fixed time step. */
class BenchmarkSceneExample(context: ExampleContext, private val scene: BenchmarkScene) : Example {
    private val graphics = BenchmarkGraphics.create(context)

    init {
        scene.setup(graphics)
    }

    override fun resize(width: Int, height: Int, pixelRatio: Double) {
        graphics.setSize(width, height, pixelRatio)
        scene.resize(width, height)
    }

    override fun render(seconds: Double) {
        scene.update(seconds)
        scene.render(graphics)
    }

    override fun dispose() {
        scene.dispose()
        graphics.dispose()
    }
}
