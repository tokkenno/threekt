package com.aitorgf.threekt.lights

import com.aitorgf.threekt.cameras.OrthographicCamera
import kotlin.js.JsExport

/** Shadow settings for a [DirectionalLight]. */
@JsExport
class DirectionalLightShadow internal constructor() : LightShadow(OrthographicCamera(-5.0, 5.0, 5.0, -5.0, 0.5, 500.0))
