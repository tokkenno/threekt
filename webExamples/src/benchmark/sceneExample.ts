import { createGraphics } from './suite';
import type { BenchmarkScene } from './scene';

/** Shows one benchmark scene as an ordinary example, animated with the wall clock instead of a fixed time step. */
export function createSceneExample(canvas: HTMLCanvasElement, scene: BenchmarkScene) {
    const graphics = createGraphics(canvas);
    scene.setup(graphics);
    return {
        render(seconds: number) {
            const width = canvas.clientWidth;
            const height = canvas.clientHeight;
            if (width === 0 || height === 0) return;
            graphics.renderer.setSize(width, height, window.devicePixelRatio);
            scene.resize(width, height);
            scene.update(seconds);
            scene.render(graphics);
        },
        dispose() {
            scene.dispose();
            graphics.dispose();
        },
    };
}
