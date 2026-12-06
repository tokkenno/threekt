package com.aitorgf.threekt.loaders.gltf

internal actual fun preloadDracoDecoder(onLoad: () -> Unit, onError: (String) -> Unit) {
    onError("DRACOLoader: A DracoDecoder must be supplied on the JVM.")
}

internal actual fun defaultDracoDecoder(): DracoDecoder =
    error("DRACOLoader: A DracoDecoder must be supplied on the JVM.")
