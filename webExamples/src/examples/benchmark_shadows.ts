import { ShadowsBenchmark } from '../benchmark/shadows';
import { createSceneExample } from '../benchmark/sceneExample';

/** One scene of the benchmark suite, animated in real time. Run `benchmark` to measure it. */
export function createExample(canvas: HTMLCanvasElement) {
    return createSceneExample(canvas, new ShadowsBenchmark());
}
