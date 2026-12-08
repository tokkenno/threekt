import {Color, Group, Mesh, PerspectiveCamera, Scene, Uniform, Uniforms} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {FontLoader, TextGeometry} from 'threekt/loaders-fonts';
import {ShaderMaterial, WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import text from './assets/fonts/helvetiker_regular.typeface.json?raw';
import {addRange, examplePanel} from './exampleControls';

const labels: [number, string][] = [
    [1e-6, 'microscopic (1µm)'], [0.001, 'minuscule (1mm)'], [0.01, 'tiny (1cm)'],
    [1, 'child-sized (1m)'], [10, 'tree-sized (10m)'], [100, 'building-sized (100m)'],
    [1000, 'medium (1km)'], [10000, 'city-sized (10km)'], [3400000, 'moon-sized (3400km)'],
    [12000000, 'planet-sized (12000km)'], [1.4e9, 'sun-sized'], [7.47e12, 'solar system-sized'],
    [9.46e15, 'gargantuan (1 light year)'], [3.086e16, 'ludicrous (1 parsec)'], [1e19, '1000 light years'],
];

export function createExample(canvas: HTMLCanvasElement) {
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const camera = new PerspectiveCamera(50, 1, 1e-6, 1e27);
    const font = new FontLoader().parse(text);
    const sphere = new SphereGeometry(0.5, 24, 12);
    const logDepth = new Uniform(0);
    const scene = new Scene();
    scene.background = Color.fromHex(0x161b22);
    labels.forEach(([size, label], index) => {
        const options = new TextGeometry.Parameters();
        options.font = font;
        options.size = 0.13;
        options.depth = 0.03;
        const glyphs = new TextGeometry(label, options);
        glyphs.computeBoundingBox();
        if (glyphs.boundingBox) glyphs.translate(-(glyphs.boundingBox.min.x + glyphs.boundingBox.max.x) / 2, 0, 0);
        const material = new ShaderMaterial(`
            varying vec3 surfaceNormal;
            varying float viewDepth;
            void main() {
                surfaceNormal = normalMatrix * normal;
                gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0);
                viewDepth = 1.0 + gl_Position.w;
            }
        `, `
            varying vec3 surfaceNormal;
            varying float viewDepth;
            uniform float logDepth;
            uniform vec3 tint;
            void main() {
                gl_FragDepth = logDepth > 0.5 ? log2(max(1.0,viewDepth)) / log2(1.0 + 1e27) : gl_FragCoord.z;
                gl_FragColor = vec4(tint * (0.25 + 0.75 * max(0.0,dot(normalize(surfaceNormal),normalize(vec3(.4,.6,1.0))))),1.0);
            }
        `, new Uniforms().set('logDepth', logDepth).set('tint', new Uniform(new Color(1, 1, 1).setHSL(index / labels.length, 0.7, 0.64))));
        const group = new Group();
        group.position.z = -size * 1.6;
        group.scale.setScalar(size);
        const title = new Mesh(glyphs, material);
        title.position.set(0, 0.51, -0.5);
        const dot = new Mesh(sphere, material);
        title.frustumCulled = dot.frustumCulled = false;
        dot.position.y = -0.15;
        group.add(title);
        group.add(dot);
        scene.add(group);
    });
    const panel = examplePanel(canvas);
    panel.append('Standard depth | Logarithmic depth');
    let zoom = 0, split = 0.5;
    addRange(panel, 'Distance (log₁₀ meters)', -6, 20, zoom, value => { zoom = value; }, 0.05);
    addRange(panel, 'Comparison divider', 0.1, 0.9, split, value => { split = value; });
    function wheel(event: WheelEvent) {
        event.preventDefault();
        zoom = Math.max(-6, Math.min(20, zoom + Math.sign(event.deltaY) * 0.15));
        const slider = panel.querySelector('input')!;
        slider.value = String(zoom);
        slider.dispatchEvent(new Event('input'));
    }
    canvas.addEventListener('wheel', wheel, {passive: false});
    return {
        render() {
            const width = canvas.clientWidth, height = canvas.clientHeight;
            if (!width || !height) return;
            renderer.setSize(width, height);
            camera.position.z = 10 ** zoom;
            const division = Math.round(width * split);
            renderer.setScissorTest(true);
            for (const [x, w, log] of [[0, division, 0], [division, width - division, 1]]) {
                renderer.setViewport(x, 0, w, height);
                renderer.setScissor(x, 0, w, height);
                camera.aspect = w / height;
                camera.updateProjectionMatrix();
                logDepth.value = log;
                renderer.render(scene, camera);
            }
            renderer.setScissorTest(false);
        },
        dispose() { canvas.removeEventListener('wheel', wheel); panel.remove(); renderer.dispose(); },
    };
}
