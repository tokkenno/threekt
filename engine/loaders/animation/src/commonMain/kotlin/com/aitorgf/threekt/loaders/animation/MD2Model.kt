package com.aitorgf.threekt.loaders.animation

import com.aitorgf.threekt.animation.AnimationClip
import com.aitorgf.threekt.core.BufferGeometry
import kotlin.js.JsExport

/** The geometry and named morph animation clips decoded by [MD2Loader]. */
@JsExport
class MD2Model(val geometry: BufferGeometry, val animations: Array<AnimationClip>)
