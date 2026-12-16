# Threekt

ThreeKt (Provisional name) is 3D Engine based on ThreeJs and implemented as Kotlin Multiplatform library.

The goal is not to achieve a 1:1 port, but to modularize and write more maintainable code, to serve as a code base that can be run on the web (WebGL), desktop (OpenGL, Vulkan) and headless environments (Software) for simulations.

Project page: <https://tokkenno.github.io/threekt/>, with the [live examples](https://tokkenno.github.io/threekt/examples/) and the [API reference](https://tokkenno.github.io/threekt/api/).

## Motivations
I've been working with Three.js for years, and although it's a great framework for the web, I've always run into a roadblock when trying to use it to solve certain problems. Specifically, I currently need to render simulations in headless environments and record them, and it seems easier to me to port the engine itself than all the software I've built on top of it.

For now, this project will be for personal use, and we’ll see how far I can get with the help of AI. If you find it useful for anything else, let me know, and we can see about building a more robust project. This is a WORK IN PROGRESS. Its use is discouraged.

## Run the Web examples

From the repository root, build the Kotlin/JS package before installing the npm workspace dependencies.

```sh
npm run build:engine
npm ci
npm start
```

Vite prints both URLs. From another device on the same network, open
`http://<development-machine-ip>:8080` or `https://<development-machine-ip>:8443`, or use the machine's name,
for example `http://<hostname>.local:8080`. The server accepts the machine's name and `.local`, `.lan` and
`.home.arpa` names; Vite rejects other host names to prevent DNS rebinding.

To build the examples for production, run `npm run build`.

### Modules and the npm package

| Module | Gradle path | JavaScript entry point |
|---|---|---|
| Vectors, matrices, bounding volumes and interpolants | `:engine:math` | `threekt/math` |
| Core scene, buffer geometry, materials and colors | `:engine:core` | `threekt` or `threekt/core` |
| Keyboard, mouse, touch, wheel and gamepad input, pointer lock and input state, with DOM and GLFW adapters | `:engine:input` | `threekt/input` |
| Orbit and trackball camera controls | `:engine:controls` | `threekt/controls` |
| Scene and mesh exporters | `:engine:exporters` | `threekt/exporters` |
| Procedural geometries, curves and shapes | `:engine:geometry` | `threekt/geometry` |
| Loop subdivision and meshoptimizer simplification | `:engine:modifiers` | `threekt/modifiers` |
| Scene and camera visualization helpers | `:engine:helpers` | `threekt/helpers` |
| glTF and Draco assets | `:engine:loaders:gltf` | `threekt/loaders-gltf` |
| Wavefront OBJ and MTL | `:engine:loaders:wavefront` | `threekt/loaders-wavefront` |
| 3MF models and assemblies | `:engine:loaders:3mf` | `threekt/loaders-3mf` |
| Autodesk 3DS meshes and materials | `:engine:loaders:3ds` | `threekt/loaders-3ds` |
| PLY geometry | `:engine:loaders:ply` | `threekt/loaders-ply` |
| STL geometry | `:engine:loaders:stl` | `threekt/loaders-stl` |
| PCD and XYZ point clouds | `:engine:loaders:pointcloud` | `threekt/loaders-pointcloud` |
| BVH and MDD motion data | `:engine:loaders:animation` | `threekt/loaders-animation` |
| Typeface fonts and text geometry | `:engine:loaders:fonts` | `threekt/loaders-fonts` |
| Radiance HDR and TGA loaders | `:engine:loaders:textures` | `threekt/loaders-textures` |
| PDB molecular structures | `:engine:loaders:pdb` | `threekt/loaders-pdb` |
| G-code toolpaths | `:engine:loaders:gcode` | `threekt/loaders-gcode` |
| MagicaVoxel VOX models | `:engine:loaders:vox` | `threekt/loaders-vox` |
| Image decoding and texture utilities | `:engine:textures` | `threekt/textures` |
| Audio and its browser adapter | `:engine:audio` | `threekt/audio` |
| Keyframe animation, clips and the animation mixer | `:engine:animation` | `threekt/animation` |
| JSON serialization | `:engine:serializers:json` | `threekt/serializers-json` |
| CBOR serialization | `:engine:serializers:cbor` | `threekt/serializers-cbor` |
| WebGL 2 and OpenGL ES 3.0 rendering | `:engine:render:gl` | `threekt/render-gl` |
| Vulkan 1.3 rendering | `:engine:render:vulkan` | None: JVM only |

`engine/.dist/npm` (`:engine:dist:npm`) links every engine module in a single Kotlin/JS compilation with
per-module granularity. That way the modules share one copy of the Kotlin runtime instead of each bundling
their own. The `threekt` npm package contains one ES module per Kotlin runtime library
(`kotlin-kotlin-stdlib.mjs`, …) and one per engine module (`threekt-core.mjs`, …), each with its own `.d.mts`
TypeScript declarations.

- `./gradlew :engine:dist:npm:npmDevelopmentPackage` writes the package to `engine/.dist/npm/build/packages/development`
  (this is what `npm run build:engine` runs and what the workspace links).
- `./gradlew :engine:dist:npm:npmProductionPackage` writes the minified package to `engine/.dist/npm/build/packages/production`

The current version is only compatible with browsers.

```ts
import { PerspectiveCamera, Scene } from 'threekt';
import { WebGL2Context, WebGLRenderer } from 'threekt/render-gl';

const renderer = new WebGLRenderer(new WebGL2Context(canvas));
renderer.render(new Scene(), new PerspectiveCamera());
```

## Run the JVM examples

```sh
./gradlew :jvmExamples:run
```

### Parameters
- `--example <id>` runs one example instead of opening the menu.
- `--renderer <gl|vulkan>` draws with OpenGL ES 3.0 (`gl`, the default) or Vulkan 1.3 (`vulkan`). The menu has the same choice. Vulkan needs a Vulkan 1.3 driver with dynamic rendering, for example Mesa's `lavapipe` on Linux; examples that need the WebGL-only `RawShaderMaterial` run only with `gl`.
- `--headless` runs without a window.
- `--software` use software rendering without a GPU. With Vulkan it prefers Mesa's `llvmpipe`.
  - `--angle-dir <path>` on Windows points to the directory with the matching `libEGL.dll` and `libGLESv2.dll` for your JVM architecture. Include that directory in `PATH` so Windows can resolve any dependencies of the DLLs.
- `--list-gpus` lists the GPUs the chosen `--renderer` can draw with, and `--gpu <number|name>` chooses one by its
  number in that list or part of its name. Vulkan chooses in a window and off screen; OpenGL ES chooses only with
  `--headless` on Linux, through EGL devices. An OpenGL ES window uses the GPU the system assigns: on Linux start the
  app with `DRI_PRIME=1` (Mesa) or `__NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia` (NVIDIA), and on
  Windows use the graphics settings. The menu shows a GPU selector for Vulkan when there are several.
- `--width <pixels>` framebuffer width.
- `--height <pixels>` framebuffer height.
- `--time <seconds>` passes a timestamp to the example's frame callback and defaults to zero.
- `--screenshot <file>` saves a screenshot after two seconds and closes the app.
- `--report <path>` with `--example benchmark` writes the benchmark report to `<path>.html` and `<path>.json`.
  With `--headless`, the benchmark runs without `--screenshot`.

### Render without a window

Can run the JVM app without a window to render offscreen and save a screenshot.

#### Dependencies
- Linux: Mesa EGL and OpenGL ES
   - Debian/Ubuntu: `libegl1 libegl-mesa0 libgles2 libgl1-mesa-dri`
- Linux with `--renderer vulkan`: the Vulkan loader and a Vulkan 1.3 driver
   - Debian/Ubuntu: `libvulkan1 mesa-vulkan-drivers`
- Windows: ANGLE with D3D11 and OpenGL ES 3 support

## Benchmark

The web and JVM example apps include the same benchmark: five scenes that mix the engine's features, which run
in series and produce a report with a score.

1. Instanced city: instancing, per-frame instance updates, hundreds of draw calls with mixed lit materials, fog.
2. Shadows and lights: directional, spot and point light shadows on physical materials.
3. PBR, environment and render to texture: metallic-roughness and physical materials, an HDR environment,
   transparency sorting, a textured floor and a live render target.
4. Particles and dynamic lines: points, line segments and buffers recomputed on the CPU every frame, additive blending.
5. Scene graph, animation and raycasting: a deep hierarchy, keyframe animation, raycasts and geometry rebuilt at runtime.

Run it on the web with `?example=benchmark`, or on the JVM with:

```sh
./gradlew :jvmExamples:run --args="--example benchmark --renderer vulkan"
./gradlew :jvmExamples:run --args="--example benchmark --headless --renderer gl --report results/gl"
```

Each scene builds its content from a seeded random generator and advances a fixed 1/60 s per frame, so every
device draws the same frames at 1280 × 720. After 30 warm-up frames it measures 600 frames, or 15 seconds at most.
Every frame waits for the GPU. A scene drawn at 60 frames per second scores 1000 points, and the total is the
geometric mean of the five scores. The JVM window disables vertical synchronization; browsers present at most
once per refresh, so the web app draws several frames per refresh and its frame times leave out compositing.

The report page (`webExamples/src/benchmark/report.html`) is shared by both apps. The JVM writes it with the JSON
result to `--report <path>` or to the working directory and opens it in the browser. Its send button POSTs the
JSON to `SUBMIT_URL`, which is empty until there is an endpoint to collect results.

Besides the scores, the result describes the machine: CPU model and threads, system memory, display, and the
GPU vendor, model, type, driver, API version, video memory, limits (texture, cube map and render buffer sizes,
samples, anisotropy, texture units…) and extensions. Each API exposes a different part of it: Vulkan reports
the driver, the device type and its device-local memory, which integrated GPUs share with the system; OpenGL ES
reports video memory only through `GL_NVX_gpu_memory_info`, `GL_ATI_meminfo` or amdgpu's sysfs files; browsers
hide the CPU model and video memory and round the system memory. Unknown values are `null`.

The scenes are written twice, in `jvmExamples/src/main/kotlin/com/aitorgf/threekt/examples/benchmark` and in
`webExamples/src/benchmark`; keep both in sync so scores stay comparable.

## API documentation

`./gradlew :dokkaGenerate` writes the API reference of every engine module to `build/dokka/html`. Each module
describes itself in the `Module.md` next to its build script.
