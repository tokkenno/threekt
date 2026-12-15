package com.aitorgf.threekt.examples

import com.aitorgf.threekt.examples.benchmark.BenchmarkSettings
import java.io.File
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Opens the example menu, or runs an example in a window or off screen. `--renderer gl` (the default) draws with
 * OpenGL ES 3.0 and `--renderer vulkan` with Vulkan. `--list-gpus` lists the GPUs the renderer can choose between
 * and `--gpu <number or name>` chooses one.
 */
fun main(args: Array<String>) {
    val flags = setOf("--headless", "--software", "--list-gpus")
    val parameters = setOf("--example", "--renderer", "--screenshot", "--width", "--height", "--time", "--angle-dir", "--report", "--gpu")
    val switches = mutableSetOf<String>()
    val options = mutableMapOf<String, String>()
    var index = 0
    while (index < args.size) {
        val option = args[index++]
        when (option) {
            in flags -> switches.add(option)
            in parameters -> {
                val value = args.getOrNull(index++)
                require(value != null && !value.startsWith("--")) { "$option requires a value." }
                options[option] = value
            }
            else -> error("Unknown option '$option'.")
        }
    }

    val headless = "--headless" in switches
    require(headless || ("--software" !in switches && options.keys.none { it in setOf("--width", "--height", "--time", "--angle-dir") })) {
        "Use --headless with --software, --width, --height, --time or --angle-dir."
    }
    val backend = options["--renderer"]?.let(RendererBackend::fromId) ?: RendererBackend.OpenGLES
    if ("--list-gpus" in switches) {
        val gpus = Gpus.list(backend, headless)
        println("${backend.title}${if (headless) " off screen" else " in a window"}: ${Gpus.describe(gpus)}")
        if (backend == RendererBackend.OpenGLES && !headless) println(Gpus.GL_WINDOW_HINT)
        exitProcess(0)
    }
    val gpu = options["--gpu"]?.let { value ->
        require("--software" !in switches) { "Use either --software or --gpu." }
        require(backend == RendererBackend.Vulkan || headless) { Gpus.GL_WINDOW_HINT }
        Gpus.resolve(value, Gpus.list(backend, headless)).index
    }
    val id = options["--example"]
    if (id == null) {
        require(!headless) { "--headless requires --example <id> and --screenshot <file.png>, or --example benchmark." }
        require("--renderer" !in options && "--gpu" !in options) {
            "--renderer and --gpu require --example <id>; choose them in the menu otherwise."
        }
        Launcher().run()
        exitProcess(0)
    }
    val entry = Examples.find(id) ?: run {
        System.err.println("Unknown example '$id'. Available: ${Examples.all.joinToString { it.id }}")
        exitProcess(1)
    }
    if (backend !in entry.backends) {
        System.err.println("$id cannot draw with ${backend.title}. Available: ${entry.backends.joinToString { it.id }}")
        exitProcess(1)
    }
    options["--report"]?.let {
        require(entry.benchmark) { "--report applies only to the benchmark." }
        System.setProperty("threekt.benchmark.report", it)
    }
    val screenshot = options["--screenshot"]?.let(::File)
    if (headless) {
        require(screenshot != null || entry.benchmark) { "--headless requires --screenshot <file.png>." }
        val width = options["--width"]?.toInt() ?: if (entry.benchmark) BenchmarkSettings.WIDTH else 960
        val height = options["--height"]?.toInt() ?: if (entry.benchmark) BenchmarkSettings.HEIGHT else 640
        val seconds = options["--time"]?.toDouble() ?: 0.0
        require(width > 0 && height > 0 && seconds.isFinite() && seconds >= 0) { "Invalid dimensions or time." }
        val runner = HeadlessExample(
            entry, backend, width, height, seconds, "--software" in switches, options["--angle-dir"]?.let { Path.of(it) }, gpu,
        )
        if (screenshot != null) runner.save(screenshot) else runner.runBenchmark()
    } else {
        ExampleWindow(entry, backend, screenshot = screenshot, gpu = gpu).run()
    }
}
