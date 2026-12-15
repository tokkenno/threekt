import { Line, Mesh, PerspectiveCamera, Points, Scene, type Camera, type Object3D, type Texture } from 'threekt';
import { WebGLRenderTarget, type WebGLRenderer } from 'threekt/render-gl';
import type { GpuInfo } from './result';

/**
 * The renderer features the benchmark scenes need beyond drawing a scene: shadows, render-to-texture and a way
 * to wait until the GPU finishes. The JVM counterpart is `BenchmarkGraphics` in jvmExamples.
 */
export class BenchmarkGraphics {
    private readonly pixel = new Uint8Array(4);

    constructor(readonly renderer: WebGLRenderer, private readonly gl: WebGL2RenderingContext) {}

    setShadows(enabled: boolean) {
        this.renderer.shadowMap.enabled = enabled;
    }

    createTarget(width: number, height: number): OffscreenTarget {
        const target = new WebGLRenderTarget(width, height);
        const renderer = this.renderer;
        return {
            texture: target.texture,
            render(scene: Scene, camera: Camera) {
                renderer.setRenderTarget(target);
                renderer.render(scene, camera);
                renderer.setRenderTarget(null);
            },
            dispose() { target.dispose(); },
        };
    }

    /**
     * Blocks until the GPU has executed every command issued so far. `gl.finish()` returns at once in browsers,
     * but reading a pixel back has to wait for the frame.
     */
    sync() {
        this.gl.readPixels(0, 0, 1, 1, this.gl.RGBA, this.gl.UNSIGNED_BYTE, this.pixel);
    }

    /**
     * The GPU, its limits and extensions, as `BenchmarkGpu` in jvmExamples. The vendor and name are unmasked when
     * the browser allows it.
     */
    gpu(): GpuInfo {
        const gl = this.gl;
        const info = gl.getExtension('WEBGL_debug_renderer_info');
        const anisotropic = gl.getExtension('EXT_texture_filter_anisotropic');
        const device = String(info ? gl.getParameter(info.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER));
        const integer = (name: number) => Number(gl.getParameter(name));
        return {
            vendor: String(info ? gl.getParameter(info.UNMASKED_VENDOR_WEBGL) : gl.getParameter(gl.VENDOR)),
            device,
            type: /swiftshader|llvmpipe|softpipe|software/i.test(device) ? 'cpu' : null,
            api: String(gl.getParameter(gl.VERSION)),
            shadingLanguage: String(gl.getParameter(gl.SHADING_LANGUAGE_VERSION)),
            driver: null,
            architecture: null,
            memoryMB: null,
            memorySource: null,
            powerPreference: gl.getContextAttributes()?.powerPreference ?? null,
            limits: {
                maxTextureSize: integer(gl.MAX_TEXTURE_SIZE),
                maxCubeMapSize: integer(gl.MAX_CUBE_MAP_TEXTURE_SIZE),
                max3DTextureSize: integer(gl.MAX_3D_TEXTURE_SIZE),
                maxArrayLayers: integer(gl.MAX_ARRAY_TEXTURE_LAYERS),
                maxRenderbufferSize: integer(gl.MAX_RENDERBUFFER_SIZE),
                maxViewport: Array.from(gl.getParameter(gl.MAX_VIEWPORT_DIMS) as Int32Array),
                maxSamples: integer(gl.MAX_SAMPLES),
                maxAnisotropy: anisotropic ? Number(gl.getParameter(anisotropic.MAX_TEXTURE_MAX_ANISOTROPY_EXT)) : null,
                maxTextureUnits: integer(gl.MAX_TEXTURE_IMAGE_UNITS),
                maxVertexAttributes: integer(gl.MAX_VERTEX_ATTRIBS),
                maxUniformBlockSize: integer(gl.MAX_UNIFORM_BLOCK_SIZE),
                maxDrawBuffers: integer(gl.MAX_DRAW_BUFFERS),
            },
            extensions: (gl.getSupportedExtensions() ?? []).slice().sort(),
        };
    }

    dispose() {
        this.renderer.dispose();
    }
}

/** A color image that scenes draw into and then sample through [texture]. */
export interface OffscreenTarget {
    readonly texture: Texture;
    render(scene: Scene, camera: Camera): void;
    dispose(): void;
}

/**
 * The Mulberry32 generator, as `BenchmarkRandom` in jvmExamples, so both platforms build identical scenes.
 */
export class BenchmarkRandom {
    constructor(private state: number) {}

    /** Returns a number in [0, 1). */
    next(): number {
        this.state = (this.state + 0x6D2B79F5) | 0;
        let t = this.state;
        t = Math.imul(t ^ (t >>> 15), 1 | t);
        t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    }

    range(min: number, max: number) { return min + (max - min) * this.next(); }

    int(count: number) { return Math.floor(this.next() * count); }
}

/**
 * One of the five benchmark scenes. It mirrors `BenchmarkScene` in jvmExamples, which builds the same scene
 * with the same random numbers, so that scores compare across platforms and renderers. Keep both in sync.
 */
export abstract class BenchmarkScene {
    readonly scene = new Scene();
    readonly camera = new PerspectiveCamera(60, 16 / 9, 0.1, 500);
    protected readonly random = new BenchmarkRandom(0x7e3779b9);
    private readonly textures: Texture[] = [];

    protected constructor(readonly id: string, readonly title: string) {}

    abstract setup(graphics: BenchmarkGraphics): void;

    abstract update(time: number): void;

    render(graphics: BenchmarkGraphics) {
        graphics.renderer.render(this.scene, this.camera);
    }

    resize(width: number, height: number) {
        this.camera.aspect = width / height;
        this.camera.updateProjectionMatrix();
    }

    protected track<T extends Texture>(texture: T): T {
        this.textures.push(texture);
        return texture;
    }

    /** Releases the geometries, materials and textures of the scene. The renderer is shared and stays alive. */
    dispose() {
        this.scene.traverse((object: Object3D) => {
            if (object instanceof Mesh) {
                object.geometry.dispose();
                object.material.dispose();
                object.materials?.forEach(material => material.dispose());
            } else if (object instanceof Points || object instanceof Line) {
                object.geometry.dispose();
                object.material.dispose();
            }
        });
        this.textures.forEach(texture => texture.dispose());
    }
}
