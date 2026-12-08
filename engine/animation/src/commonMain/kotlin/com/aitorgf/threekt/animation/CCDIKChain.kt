package com.aitorgf.threekt.animation

import kotlin.js.JsExport

/** A chain of link indices ordered from the effector's parent towards the root of the skeleton. */
@JsExport
class CCDIKChain(val target: Int, val effector: Int, val links: Array<CCDIKLink>, val iteration: Int = 1)
