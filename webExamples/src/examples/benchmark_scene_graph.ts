import { SceneGraphBenchmark } from '../benchmark/sceneGraph';
import { createSceneExample } from '../benchmark/sceneExample';

/** One scene of the benchmark suite, animated in real time. Run `benchmark` to measure it. */
export function createExample(canvas: HTMLCanvasElement) {
    return createSceneExample(canvas, new SceneGraphBenchmark());
}
