/**
 * Settings and result format shared with the JVM benchmark (`BenchmarkSettings` and `BenchmarkResult` in
 * jvmExamples). Change both together so that scores stay comparable.
 */
export const settings = {
    width: 1280,
    height: 720,
    warmupFrames: 30,
    maxWarmupSeconds: 10,
    measuredFrames: 600,
    maxMeasuredSeconds: 15,
    timeStep: 1 / 60,
    referenceFps: 60,
    referenceScore: 1000,
    formatVersion: 2,
} as const;

/** Where and how the suite ran, as `BenchmarkPlatform` in jvmExamples. Unknown values are null. */
export interface Platform {
    platform: 'web' | 'jvm';
    renderer: string;
    mode: string;
    width: number;
    height: number;
    os: string;
    runtime: string;
    cpu: { model: string | null; cores: number; arch: string | null };
    /** Sizes in MiB. Browsers round the system memory and cap it, so it is approximate there. */
    memory: { systemMB: number | null; heapMB: number | null; approximate: boolean };
    gpu: GpuInfo;
    /** The display in physical pixels, or null when the suite runs headless. */
    display: { width: number; height: number; pixelRatio: number; refreshRate: number | null } | null;
}

/**
 * The GPU as the graphics API describes it, as `BenchmarkGpu` in jvmExamples. The limit names are the same for
 * WebGL, OpenGL ES and Vulkan. Browsers do not expose the video memory.
 */
export interface GpuInfo {
    vendor: string | null;
    device: string;
    type: string | null;
    api: string | null;
    shadingLanguage: string | null;
    driver: string | null;
    /** The GPU architecture, from WebGPU where the browser has it. */
    architecture: string | null;
    memoryMB: number | null;
    memorySource: string | null;
    /** The `powerPreference` the WebGL context was created with; null on the JVM. */
    powerPreference?: string | null;
    limits: {
        maxTextureSize: number; maxCubeMapSize: number; max3DTextureSize: number; maxArrayLayers: number;
        maxRenderbufferSize: number; maxViewport: number[]; maxSamples: number; maxAnisotropy: number | null;
        maxTextureUnits: number; maxVertexAttributes: number; maxUniformBlockSize: number; maxDrawBuffers: number;
    };
    extensions: string[];
}

export interface TestResult {
    id: string;
    title: string;
    score: number;
    fps: number;
    frames: number;
    seconds: number;
    setupMs: number;
    complete: boolean;
    frameMs: { mean: number; p50: number; p95: number; p99: number; max: number };
}

export interface BenchmarkResult {
    format: 'threekt-benchmark';
    version: number;
    date: string;
    score: number;
    platform: Platform;
    settings: {
        warmupFrames: number; measuredFrames: number; maxMeasuredSeconds: number; timeStep: number; referenceFps: number;
    };
    tests: TestResult[];
}

const round = (value: number, decimals: number) => Math.round(value * 10 ** decimals) / 10 ** decimals;

/** Summarizes the frame times of one scene, in milliseconds. */
export function testResult(id: string, title: string, setupMs: number, frameTimes: number[], complete: boolean): TestResult {
    const seconds = frameTimes.reduce((sum, time) => sum + time, 0) / 1000;
    const fps = seconds > 0 ? frameTimes.length / seconds : 0;
    const sorted = [...frameTimes].sort((a, b) => a - b);
    const percentile = (fraction: number) =>
        sorted.length === 0 ? 0 : sorted[Math.min(sorted.length - 1, Math.max(0, Math.floor(sorted.length * fraction)))];
    return {
        id, title,
        score: Math.round(settings.referenceScore * fps / settings.referenceFps),
        fps: round(fps, 2),
        frames: frameTimes.length,
        seconds: round(seconds, 3),
        setupMs: round(setupMs, 1),
        complete,
        frameMs: {
            mean: round(sorted.length ? seconds * 1000 / sorted.length : 0, 3),
            p50: round(percentile(0.5), 3),
            p95: round(percentile(0.95), 3),
            p99: round(percentile(0.99), 3),
            max: round(sorted.at(-1) ?? 0, 3),
        },
    };
}

/** Builds the suite result. Its score is the geometric mean of the scene scores. */
export function suiteResult(platform: Platform, tests: TestResult[]): BenchmarkResult {
    const score = tests.length === 0 ? 0
        : Math.round(Math.exp(tests.reduce((sum, test) => sum + Math.log(Math.max(test.score, 1)), 0) / tests.length));
    return {
        format: 'threekt-benchmark',
        version: settings.formatVersion,
        date: new Date().toISOString(),
        score,
        platform,
        settings: {
            warmupFrames: settings.warmupFrames,
            measuredFrames: settings.measuredFrames,
            maxMeasuredSeconds: settings.maxMeasuredSeconds,
            timeStep: settings.timeStep,
            referenceFps: settings.referenceFps,
        },
        tests,
    };
}

/** The report page shared with the JVM app, filled with [result]. */
export function reportHtml(template: string, result: BenchmarkResult): string {
    return template.replace('__BENCHMARK_RESULT__', JSON.stringify(result).replace(/<\//g, '<\\/'));
}
