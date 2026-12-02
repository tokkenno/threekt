package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.PerspectiveCamera
import kotlin.js.JsExport

/** Shadow settings for a [PointLight]. */
@JsExport
class PointLightShadow internal constructor() : LightShadow(PerspectiveCamera(90.0, 1.0, 0.5, 500.0))
