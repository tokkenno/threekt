package com.aitorgf.threekt.examples

import com.aitorgf.threekt.controls.InputSurface

/**
 * An example in the menu: its upstream Three.js [id], a Spanish [title], the [backends] it can draw with, and its
 * factory, which receives a context of one of those backends. A [benchmark] runs in a fixed 1280 × 720 window
 * without vertical synchronization, and headless without a screenshot.
 */
class ExampleEntry(
    val id: String,
    val title: String,
    val backends: Set<RendererBackend>,
    val benchmark: Boolean = false,
    val create: (ExampleContext, InputSurface) -> Example,
)
