package com.aitorgf.threekt.objects

import com.aitorgf.threekt.core.Object3D
import kotlin.js.JsExport

/**
 * A bone, which is part of a [Skeleton]. The skeleton in turn is used by the [SkinnedMesh].
 *
 * Bones are almost identical to a blank [Object3D]:
 *
 * ```kotlin
 * val root = Bone()
 * val child = Bone()
 * root.add(child)
 * child.position.y = 5.0
 * ```
 *
 * Threekt deviation: `isBone` is replaced by Kotlin's `is Bone` check.
 */
@JsExport
class Bone : Object3D() {
    override fun clone(recursive: Boolean): Bone = Bone().copy(this, recursive) as Bone
}
