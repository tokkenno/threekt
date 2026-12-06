import {Color, Mesh, MeshPhysicalMaterial, PerspectiveCamera, Scene} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {PMREMGenerator, WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';

/** Uniform background color of the environment scene, as upstream. */
const COLOR = 0xcccccc;

/**
 * Port of `webgl_furnace_test`: an 11×11 grid of physical spheres (roughness increases left to right, metalness
 * top to bottom) lit only by a PMREM of a uniformly colored scene. With energy-conserving shading every sphere
 * should nearly vanish against the identically colored background.
 *
 * Deviations: the lil-gui "Tint for Visibility" control is a checkbox in the example panel, and since the gallery
 * calls `render()` every animation frame, the scene is only redrawn when it changed (tint toggled) or the canvas
 * size changed, matching upstream's on-demand rendering.
 */
export function createExample(canvas: HTMLCanvasElement) {
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const scene = new Scene();
    const camera = new PerspectiveCamera(40, 1, 1, 30);
    camera.position.set(0, 0, 18);

    // Environment: an empty scene whose background is the furnace color, prefiltered into a radiance map.
    const envScene = new Scene();
    envScene.background = Color.fromHex(COLOR);
    const pmremGenerator = new PMREMGenerator(renderer);
    const radianceTarget = pmremGenerator.fromScene(envScene);
    pmremGenerator.dispose();
    scene.background = envScene.background;

    const geometry = new SphereGeometry(0.4, 32, 16);
    const materials: MeshPhysicalMaterial[] = [];
    for (let x = 0; x <= 10; x++) {
        for (let y = 0; y <= 10; y++) {
            const material = new MeshPhysicalMaterial(Color.fromHex(0xffffff));
            material.roughness = x / 10;
            material.metalness = y / 10;
            material.envMap = radianceTarget.texture;
            material.envMapIntensity = 1;
            material.transmission = 0;
            material.ior = 1.5;
            materials.push(material);
            const mesh = new Mesh(geometry, material);
            mesh.position.x = x - 5;
            mesh.position.y = 5 - y;
            scene.add(mesh);
        }
    }

    // Render on demand: redraw after a change or when the drawing buffer size differs from the last frame.
    let dirty = true;
    let lastWidth = -1;
    let lastHeight = -1;

    const panel = examplePanel(canvas);
    addToggle(panel, 'Tint for Visibility', false, tint => {
        for (const material of materials) material.color.setHex(tint ? 0xccccff : 0xffffff);
        dirty = true;
    });

    return {
        render() {
            if (!fitPerspective(canvas, camera, renderer)) return;
            const width = canvas.width;
            const height = canvas.height;
            if (!dirty && width === lastWidth && height === lastHeight) return;
            lastWidth = width;
            lastHeight = height;
            dirty = false;
            renderer.render(scene, camera);
        },
        dispose() {
            panel.remove();
            geometry.dispose();
            for (const material of materials) material.dispose();
            radianceTarget.dispose();
            renderer.dispose();
        },
    };
}
