package com.aitorgf.threekt.core

/** Uses the JavaScript `ToInt32` conversion of the `|` operator, the one integer typed arrays apply. */
internal actual fun doubleToInt(value: Double): Int = js("value | 0").unsafeCast<Int>()
