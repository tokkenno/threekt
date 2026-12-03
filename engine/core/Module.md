# Module threekt-core

The renderer-agnostic engine: the scene graph, objects, cameras, lights, materials, textures, colors and the
`Renderer` interface. It builds on `threekt-math` and adds the math members that need core types, such as
`Box3.setFromObject` or `Vector3.project`, as extension functions, which JavaScript calls through holder classes
such as `CoreBox3.setFromObject(box, object)`. It never talks to a graphics API, so every renderer module builds
on it.

npm: `threekt` (or `threekt/core`). Gradle: `:engine:core`.
