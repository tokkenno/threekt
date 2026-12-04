package com.aitorgf.threekt.serializers

import kotlin.js.JsExport

/**
 * A property named [name] with a [value] of a primitive type: [Boolean], [Int], [Double], [String], one of
 * their arrays ([BooleanArray], [IntArray], [DoubleArray], `Array<String>`), [FloatArray] or [LongArray].
 * Enums are stored by name and colors as their linear `[r, g, b]` components.
 */
@JsExport
class ValueNode<out T>(name: String, val value: T) : SerializedNode(name)
