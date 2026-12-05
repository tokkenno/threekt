# Module threekt-animation

Keyframe animation ported from Three.js `src/animation`: keyframe tracks, animation clips, the animation
mixer with its actions, and animation object groups. Property bindings resolve track names such as
`.material.opacity` or `.morphTargetInfluences[smile]` through typed accessors instead of dynamic property
lookup; `PropertyBinding.addPropertyResolver` lets applications animate properties of their own classes.

npm: `threekt/animation`. Gradle: `:engine:animation`.
