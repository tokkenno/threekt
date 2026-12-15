import { WebGL2Context, WebGLRenderer } from 'threekt/render-gl';
import { CityBenchmark } from './city';
import { ParticlesBenchmark } from './particles';
import { PbrBenchmark } from './pbr';
import reportTemplate from './report.html?raw';
import { reportHtml, settings, suiteResult, testResult, type BenchmarkResult, type TestResult } from './result';
import { SceneGraphBenchmark } from './sceneGraph';
import { BenchmarkGraphics, type BenchmarkScene } from './scene';
import { ShadowsBenchmark } from './shadows';
import { collectSystem, deviceMemoryMB, heapMB, type BrowserSystem } from './system';

/** All benchmark scenes in suite order, as `BenchmarkScene.factories` in jvmExamples. */
export const scenes: (() => BenchmarkScene)[] = [
    () => new CityBenchmark(),
    () => new ShadowsBenchmark(),
    () => new PbrBenchmark(),
    () => new ParticlesBenchmark(),
    () => new SceneGraphBenchmark(),
];

/** Creates the WebGL renderer of a benchmark on [canvas]. */
export function createGraphics(canvas: HTMLCanvasElement) {
    const context = new WebGL2Context(canvas);
    return new BenchmarkGraphics(new WebGLRenderer(context), context.gl as WebGL2RenderingContext);
}

/**
 * Runs the five scenes one after another at a fixed 1280 × 720 drawing buffer, as `BenchmarkSuite` in
 * jvmExamples does. Browsers present at most once per display refresh, so each animation frame draws as many
 * benchmark frames as fit in [frameBudget] milliseconds, each followed by a GPU sync. A frame time spans the
 * scene update, the draw calls and the GPU work, but not the browser's compositing.
 */
export class BenchmarkSuite {
    private readonly graphics: BenchmarkGraphics;
    private readonly results: TestResult[] = [];
    private next = 0;
    private current: BenchmarkScene | undefined;
    private setupMs = 0;
    private frame = 0;
    private warmupStart = 0;
    private frameTimes: number[] = [];
    private readonly frameBudget = 12;
    private system: BrowserSystem | undefined;
    finished = false;

    constructor(canvas: HTMLCanvasElement, private readonly onProgress: (text: string, fraction: number) => void) {
        this.graphics = createGraphics(canvas);
        this.graphics.renderer.setSize(settings.width, settings.height, 1);
        // Resolves long before the suite finishes; the report falls back to the synchronous values otherwise.
        collectSystem().then(system => { this.system = system; }, () => {});
    }

    /** Draws benchmark frames for one animation frame. Returns the result once the last scene has finished. */
    step(): BenchmarkResult | undefined {
        if (this.finished) return undefined;
        const start = performance.now();
        do {
            const result = this.drawFrame();
            if (result) return result;
        } while (performance.now() - start < this.frameBudget);
        return undefined;
    }

    private drawFrame(): BenchmarkResult | undefined {
        let scene = this.current;
        if (!scene) {
            scene = this.startNext();
            if (!scene) return this.finish();
            return undefined;
        }
        const measured = this.frameTimes.length;
        const measuredSeconds = this.frameTimes.reduce((sum, time) => sum + time, 0) / 1000;
        if (measured >= settings.measuredFrames || (measured > 0 && measuredSeconds >= settings.maxMeasuredSeconds)) {
            this.endCurrent(scene, measured >= settings.measuredFrames);
            return undefined;
        }
        const measuring = this.frame >= settings.warmupFrames ||
            (this.frame > 0 && (performance.now() - this.warmupStart) / 1000 >= settings.maxWarmupSeconds);
        const begin = performance.now();
        scene.update(this.frame * settings.timeStep);
        scene.render(this.graphics);
        this.graphics.sync();
        if (measuring) this.frameTimes.push(performance.now() - begin);
        this.frame++;
        const done = this.next - 1 + (measuring ? measured / settings.measuredFrames : 0);
        this.onProgress(`${this.next}/${scenes.length} · ${scene.title}${measuring ? '' : ' (warming up)'}`, done / scenes.length);
        return undefined;
    }

    private startNext(): BenchmarkScene | undefined {
        const factory = scenes[this.next++];
        if (!factory) return undefined;
        const start = performance.now();
        const scene = factory();
        scene.setup(this.graphics);
        scene.resize(settings.width, settings.height);
        this.setupMs = performance.now() - start;
        this.current = scene;
        this.frame = 0;
        this.frameTimes = [];
        this.warmupStart = performance.now();
        return scene;
    }

    private endCurrent(scene: BenchmarkScene, complete: boolean) {
        const result = testResult(scene.id, scene.title, this.setupMs, this.frameTimes, complete);
        this.results.push(result);
        console.info(`Benchmark ${scene.title}: ${result.fps.toFixed(1)} fps, ${result.score} points`);
        scene.dispose();
        this.graphics.setShadows(false);
        this.current = undefined;
    }

    private finish(): BenchmarkResult {
        this.finished = true;
        const adapter = this.system?.adapter;
        const gpu = this.graphics.gpu();
        if (adapter) gpu.architecture = [adapter.vendor, adapter.architecture].filter(Boolean).join(' ') || null;
        const result = suiteResult({
            platform: 'web',
            renderer: 'WebGL 2',
            mode: document.visibilityState === 'visible' ? 'window' : 'background',
            width: settings.width,
            height: settings.height,
            os: this.system?.os ?? platformName(),
            runtime: navigator.userAgent,
            cpu: { model: null, cores: navigator.hardwareConcurrency ?? 0, arch: this.system?.arch ?? null },
            memory: { systemMB: deviceMemoryMB(), heapMB: heapMB(), approximate: true },
            gpu,
            display: {
                width: Math.round(screen.width * devicePixelRatio),
                height: Math.round(screen.height * devicePixelRatio),
                pixelRatio: devicePixelRatio,
                refreshRate: null,
            },
        }, this.results);
        console.info(`Benchmark score: ${result.score}`);
        return result;
    }

    dispose() {
        this.current?.dispose();
        this.current = undefined;
        this.graphics.dispose();
    }
}

function platformName(): string {
    const data = (navigator as Navigator & { userAgentData?: { platform?: string; mobile?: boolean } }).userAgentData;
    if (data?.platform) return data.platform + (data.mobile ? ' (mobile)' : '');
    return navigator.platform || 'Unknown';
}

/** The report page for [result]. */
export function createReport(result: BenchmarkResult): string {
    return reportHtml(reportTemplate, result);
}
