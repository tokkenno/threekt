# Module threekt-audio

Positional and global audio ported from Three.js `src/audio`, with `AudioLoader`. The logic is common code
that talks to the platform through the `AudioGraph*` interfaces; `WebAudioContext` implements them with
Web Audio in the browser. The JVM has no audio backend yet.

npm: `threekt/audio`. Gradle: `:engine:audio`.
