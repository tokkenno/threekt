package com.aitorgf.threekt.examples.benchmark

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Settings shared by the JVM and web benchmarks. `webExamples/src/benchmark/suite.ts` uses the same values;
 * change both together so that scores stay comparable.
 */
object BenchmarkSettings {
    /** Drawing buffer size the suite asks for. */
    const val WIDTH = 1280
    const val HEIGHT = 720

    /** Frames drawn after a scene is built and before measuring, for shader compilation and uploads. */
    const val WARMUP_FRAMES = 30

    /** Upper bound of the warm-up, for very slow devices. */
    const val MAX_WARMUP_SECONDS = 10.0

    /** Frames measured per scene. */
    const val MEASURED_FRAMES = 600

    /** The measurement stops earlier when it takes longer than this. */
    const val MAX_MEASURED_SECONDS = 15.0

    /** Scene time advanced per frame, so every device draws the same frames whatever its speed. */
    const val TIME_STEP = 1.0 / 60.0

    /** A scene drawn at this rate scores [REFERENCE_SCORE] points. */
    const val REFERENCE_FPS = 60.0
    const val REFERENCE_SCORE = 1000.0

    const val FORMAT_VERSION = 2
}

/** Measurements of one benchmark scene. [frameTimes] are in milliseconds. */
class BenchmarkTestResult(
    val id: String,
    val title: String,
    val setupMilliseconds: Double,
    val frameTimes: DoubleArray,
    val complete: Boolean,
) {
    val seconds = frameTimes.sum() / 1000.0
    val fps = if (seconds > 0) frameTimes.size / seconds else 0.0
    val score = (BenchmarkSettings.REFERENCE_SCORE * fps / BenchmarkSettings.REFERENCE_FPS).roundToInt()

    private val sorted = frameTimes.sortedArray()

    /** The [fraction] percentile of the frame times, by the nearest-rank method. */
    fun percentile(fraction: Double): Double =
        if (sorted.isEmpty()) 0.0 else sorted[((sorted.size * fraction).toInt()).coerceIn(0, sorted.size - 1)]

    val mean get() = if (frameTimes.isEmpty()) 0.0 else frameTimes.average()
    val max get() = sorted.lastOrNull() ?: 0.0
}

/** Where and how the suite ran. [display] is null when the suite runs headless. */
class BenchmarkPlatform(
    val platform: String,
    val renderer: String,
    val mode: String,
    val width: Int,
    val height: Int,
    val os: String,
    val runtime: String,
    val cpu: BenchmarkCpu,
    val memory: BenchmarkMemory,
    val gpu: BenchmarkGpu,
    val display: BenchmarkDisplay?,
) {
    fun toJson() = mapOf(
        "platform" to platform, "renderer" to renderer, "mode" to mode, "width" to width, "height" to height,
        "os" to os, "runtime" to runtime, "cpu" to cpu.toJson(), "memory" to memory.toJson(), "gpu" to gpu.toJson(),
        "display" to display?.toJson(),
    )
}

/** The outcome of a whole suite run. [score] is the geometric mean of the scene scores. */
class BenchmarkResult(val date: String, val platform: BenchmarkPlatform, val tests: List<BenchmarkTestResult>) {
    val score: Int = if (tests.isEmpty()) 0 else exp(tests.sumOf { ln(max(it.score, 1).toDouble()) } / tests.size).roundToInt()

    /** The result as JSON, in the format that the report and the web benchmark share. */
    fun toJson(): String = buildString {
        appendJson(
            mapOf(
                "format" to "threekt-benchmark",
                "version" to BenchmarkSettings.FORMAT_VERSION,
                "date" to date,
                "score" to score,
                "platform" to platform.toJson(),
                "settings" to mapOf(
                    "warmupFrames" to BenchmarkSettings.WARMUP_FRAMES,
                    "measuredFrames" to BenchmarkSettings.MEASURED_FRAMES,
                    "maxMeasuredSeconds" to BenchmarkSettings.MAX_MEASURED_SECONDS,
                    "timeStep" to BenchmarkSettings.TIME_STEP,
                    "referenceFps" to BenchmarkSettings.REFERENCE_FPS,
                ),
                "tests" to tests.map { test ->
                    mapOf(
                        "id" to test.id,
                        "title" to test.title,
                        "score" to test.score,
                        "fps" to test.fps.round(2),
                        "frames" to test.frameTimes.size,
                        "seconds" to test.seconds.round(3),
                        "setupMs" to test.setupMilliseconds.round(1),
                        "complete" to test.complete,
                        "frameMs" to mapOf(
                            "mean" to test.mean.round(3),
                            "p50" to test.percentile(0.5).round(3),
                            "p95" to test.percentile(0.95).round(3),
                            "p99" to test.percentile(0.99).round(3),
                            "max" to test.max.round(3),
                        ),
                    )
                },
            ),
        )
    }

    /** A self-contained HTML report built from the template that the web benchmark also uses. */
    fun toHtml(): String {
        val template = checkNotNull(BenchmarkResult::class.java.getResource("/benchmark/report.html")) {
            "The benchmark report template is missing from the resources."
        }.readText()
        return template.replace("__BENCHMARK_RESULT__", toJson().replace("</", "<\\/"))
    }

    private fun Double.round(decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10 }
        return (this * factor).roundToInt() / factor
    }

    private fun StringBuilder.appendJson(value: Any?) {
        when (value) {
            null -> append("null")
            is String -> appendString(value)
            is Double -> append(if (value.isFinite()) value.toString() else "null")
            is Float -> appendJson(value.toDouble())
            is Number, is Boolean -> append(value.toString())
            is Map<*, *> -> {
                append('{')
                value.entries.forEachIndexed { index, (key, item) ->
                    if (index > 0) append(',')
                    appendString(key.toString())
                    append(':')
                    appendJson(item)
                }
                append('}')
            }
            is Iterable<*> -> {
                append('[')
                value.forEachIndexed { index, item ->
                    if (index > 0) append(',')
                    appendJson(item)
                }
                append(']')
            }
            else -> appendString(value.toString())
        }
    }

    private fun StringBuilder.appendString(value: String) {
        append('"')
        for (char in value) {
            when {
                char == '"' -> append("\\\"")
                char == '\\' -> append("\\\\")
                char == '\n' -> append("\\n")
                char < ' ' -> append("\\u").append(char.code.toString(16).padStart(4, '0'))
                else -> append(char)
            }
        }
        append('"')
    }
}
