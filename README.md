# Threekt

ThreeKt (Provisional name) is 3D Engine based on ThreeJs and implemented as Kotlin Multiplatform library.

The goal is not to achieve a 1:1 port, but to modularize and write more maintainable code, to serve as a code base that can be run on the web (WebGL), desktop (OpenGL, Vulkan) and headless environments (Software) for simulations.

Project page: <https://tokkenno.github.io/threekt/>, with the [live examples](https://tokkenno.github.io/threekt/examples/) and the [API reference](https://tokkenno.github.io/threekt/api/).

## Motivations
I've been working with Three.js for years, and although it's a great framework for the web, I've always run into a roadblock when trying to use it on certain platforms. Specifically, I currently need to render simulations in headless environments and record them, and it seems easier to me to port the engine itself than all the software I've built on top of it.

For now, this project will be for personal use, and we’ll see how far I can get with the help of AI. If you find it useful for anything else, let me know, and we can see about building a more robust project. This is a WORK IN PROGRESS. Its use is discouraged.

## Run the Web examples

From the repository root, build the Kotlin/JS package before installing the npm workspace dependencies.

```sh
npm run build:engine
npm ci
npm start
```

Vite prints both URLs. From another device on the same network, open
`http://<development-machine-ip>:8080` or `https://<development-machine-ip>:8443`.

HTTPS uses a self-signed certificate generated locally with OpenSSL. To avoid browser trust errors, trust
the public certificate printed at startup on the device you are testing from, or set
`THREEKT_HTTPS_CERT` and `THREEKT_HTTPS_KEY` to the absolute paths of your own PEM certificate and key
before starting the app.

To build the examples for production, run `npm run build`.

### Modules and the npm package

| Module | Gradle path | JavaScript entry point |
|---|---|---|
| Vectors, matrices, bounding volumes and interpolants | `:engine:math` | `threekt/math` |
| Core scene, buffer geometry, materials and colors | `:engine:core` | `threekt` or `threekt/core` |
| Camera controls and DOM input | `:engine:controls` | `threekt/controls` |
| Scene and mesh exporters | `:engine:exporters` | `threekt/exporters` |
| Procedural geometries, curves and shapes | `:engine:geometry` | `threekt/geometry` |
| Scene and camera visualization helpers | `:engine:helpers` | `threekt/helpers` |
| File format loaders and text geometry | `:engine:loaders` | `threekt/loaders` |
| Audio and its browser adapter | `:engine:audio` | `threekt/audio` |
| WebGL 2 and OpenGL ES 3.0 rendering | `:engine:render:gl` | `threekt/render-gl` |

The math module has no dependencies, and the core depends on it. Math members that need core types, such as
`Box3.setFromObject` or `Vector3.project`, are Kotlin extension functions in the core; JavaScript imports them from
`threekt` as static methods of a holder class named after the module and the extended class, for example
`CoreVector3.project(vector, camera)` or `CoreBox3.setFromObject(box, object)`.

The four optional modules depend on the core. Loaders also use geometry for fonts and text extrusion.
Kotlin package names remain the same, so Kotlin applications add Gradle dependencies for the modules they use.

Renderers depend on the core and implement its `Renderer` interface. Applications can pass a renderer instance
to code that takes this interface. Scene render callbacks also receive it. The GL module owns the concrete renderer,
platform contexts, render targets and GLSL shader materials. Future backends such as DirectX and Vulkan can live
under `engine/render/` and implement the same contract.

```ts
import { PerspectiveCamera, Scene } from 'threekt';
import { WebGL2Context, WebGLRenderer } from 'threekt/render-gl';

const renderer = new WebGLRenderer(new WebGL2Context(canvas));
renderer.render(new Scene(), new PerspectiveCamera());
```

For JavaScript, `engine/.dist/npm` (`:engine:dist:npm`) links every engine module in a single Kotlin/JS compilation with
per-module granularity. That way the modules share one copy of the Kotlin runtime instead of each bundling
their own. The `threekt` npm package contains one ES module per Kotlin runtime library
(`kotlin-kotlin-stdlib.mjs`, …) and one per engine module (`threekt-core.mjs`, …), each with its own `.d.mts`
TypeScript declarations.

- `./gradlew :engine:dist:npm:npmDevelopmentPackage` writes the package to `engine/.dist/npm/build/packages/development`
  (this is what `npm run build:engine` runs and what the workspace links).
- `./gradlew :engine:dist:npm:npmProductionPackage` writes the minified package to `engine/.dist/npm/build/packages/production`.

## Run the JVM examples

```sh
./gradlew :jvmExamples:run
```

The menu lists the available examples. To open one directly, pass its upstream ID, for example `./gradlew :jvmExamples:run --args="--example webgl_buffergeometry_rawshader"`.

### Parameters
- `--headless` runs without a window.
- `--software` use software rendering without a GPU.
  - `--angle-dir <path>` on Windows points to the directory with the matching `libEGL.dll` and `libGLESv2.dll` for your JVM architecture. Include that directory in `PATH` so Windows can resolve any dependencies of the DLLs.
- `--width <pixels>` framebuffer width.
- `--height <pixels>` framebuffer height.
- `--time <seconds>` passes a timestamp to the example's frame callback and defaults to zero.
- `--screenshot <file>` saves a screenshot after two seconds and closes the app.

### Render without a window

Can run the JVM app without a window to render offscreen and save a screenshot.

#### Dependencies
- Linux: Mesa EGL and OpenGL ES
   - Debian/Ubuntu: `libegl1 libegl-mesa0 libgles2 libgl1-mesa-dri`
- Windows: ANGLE with D3D11 and OpenGL ES 3 support

## API documentation

`./gradlew :dokkaGenerate` writes the API reference of every engine module to `build/dokka/html`. Each module
describes itself in the `Module.md` next to its build script.

## Project page

The `Pages` workflow publishes the front page in `site/`, the API reference under `api/` and the web examples
under `examples/` to GitHub Pages on every push to `master`. In the repository settings, Pages must use
**GitHub Actions** as its source.
