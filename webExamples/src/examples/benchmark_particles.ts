import { ParticlesBenchmark } from '../benchmark/particles';
import { createSceneExample } from '../benchmark/sceneExample';

/** One scene of the benchmark suite, animated in real time. Run `benchmark` to measure it. */
export function createExample(canvas: HTMLCanvasElement) {
    return createSceneExample(canvas, new ParticlesBenchmark());
}
