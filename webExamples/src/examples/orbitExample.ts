import {PerspectiveCamera, Scene} from 'threekt';
import {DomInputSurface, OrbitControls} from 'threekt/controls';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {fitPerspective} from './fitPerspective';

type Point = [number, number, number];

export function orbitExample(canvas: HTMLCanvasElement, position: Point, target: Point = [0, 0, 0], fov = 45, near = 0.1, far = 1000) {
    const scene = new Scene();
    const camera = new PerspectiveCamera(fov, 1, near, far);
    camera.position.set(...position);
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.target.set(...target);
    controls.update();
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    return {
        scene, camera, renderer, controls,
        frame(update: (seconds: number) => void = () => {}, cleanup: () => void = () => {}) {
            return {
                render(seconds: number) {
                    if (!fitPerspective(canvas, camera, renderer)) return;
                    update(seconds);
                    controls.update();
                    renderer.render(scene, camera);
                },
                dispose() {
                    cleanup();
                    controls.dispose();
                    renderer.dispose();
                },
            };
        },
    };
}
