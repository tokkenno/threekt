# Module threekt-modifiers

Geometry modifiers from Three.js `examples/jsm/modifiers`: `LoopSubdivision`, which smooths triangle meshes and
keeps their UV seams, and `SimplifyModifier`, which collapses edges with meshoptimizer. The simplifier takes its
meshoptimizer backend as a parameter; `BrowserMeshoptSimplifier` loads the packaged WebAssembly build in the
browser.

npm: `threekt/modifiers`. Gradle: `:engine:modifiers`.
