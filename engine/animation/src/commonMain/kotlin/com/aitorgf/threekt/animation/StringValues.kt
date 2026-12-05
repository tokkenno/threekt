package com.aitorgf.threekt.animation

/**
 * Numbers that stand for the strings of [tracks.StringKeyframeTrack] values, so that string tracks are
 * sampled and mixed in number buffers. Strings are added on first use and never removed.
 */
internal object StringValues {
    private val strings = mutableListOf<String>()
    private val indices = mutableMapOf<String, Int>()

    /** Returns the number that stands for [string], adding it when it is new. */
    fun indexOf(string: String): Double = indices.getOrPut(string) {
        strings.add(string)
        strings.size - 1
    }.toDouble()

    /** Returns the string for [index], or an empty string when no string has that number. */
    operator fun get(index: Double): String = strings.getOrNull(index.toInt()) ?: ""
}
