import {
    Color,
    CubeTexture,
    DirectionalLight,
    ImageTexture,
    Mesh,
    MeshStandardMaterial,
    PerspectiveCamera,
    Scene,
} from 'threekt';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {SphereGeometry} from 'threekt/geometry';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {cubeFaces, loadExampleCubeMap} from './exampleCubeMap';
import {addEnvironment} from './exampleEnvironment';
import {fitPerspective} from './fitPerspective';

import {addProbePreview, probeFromCubeTexture} from './exampleLightProbe';

export async function createExample(canvas: HTMLCanvasElement) {
    const faces = await loadExampleCubeMap('pisa');
    const cube = new CubeTexture(cubeFaces.map(face => faces.get(face)!.value as ImageTexture));
    const scene = new Scene();
    addEnvironment(scene, faces, 100);

    const probe = probeFromCubeTexture(cube);
    probe.position.set(-10, 0, 0);
    scene.add(probe);
    const preview = addProbePreview(scene, probe);
    const directional = new DirectionalLight(Color.fromHex(0xffffff), 0.6);
    directional.position.set(10, 10, 10);
    scene.add(directional);

    const material = new MeshStandardMaterial();
    material.roughness = 0;
    material.envMap = cube;
    scene.add(new Mesh(new SphereGeometry(5, 64, 32), material));

    const camera = new PerspectiveCamera(40, 1, 1, 1000);
    camera.position.z = 30;
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.minDistance = 10;
    controls.maxDistance = 50;
    controls.enablePan = false;

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const panel = document.createElement('aside');
    panel.className = 'example-panel';
    function addIntensity(name: string, value: number, update: (intensity: number) => void) {
        const label = document.createElement('label');
        label.className = 'example-setting';
        const title = document.createElement('span');
        title.textContent = name;
        const input = document.createElement('input');
        input.type = 'range';
        input.min = '0';
        input.max = '1';
        input.step = '0.02';
        input.valueAsNumber = value;
        const output = document.createElement('output');
        output.value = value.toFixed(2);
        input.addEventListener('input', () => {
            update(input.valueAsNumber);
            output.value = input.valueAsNumber.toFixed(2);
        });
        label.append(title, output, input);
        panel.append(label);
    }
    addIntensity('Light probe', probe.intensity, intensity => {
        probe.intensity = intensity;
        preview.color.setRGB(intensity, intensity, intensity);
    });
    addIntensity('Directional light', directional.intensity, intensity => { directional.intensity = intensity; });
    addIntensity('Environment map', material.envMapIntensity, intensity => { material.envMapIntensity = intensity; });
    canvas.parentElement?.append(panel);

    return {
        render() {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            renderer.render(scene, camera);
        },
        dispose() {
            controls.dispose();
            renderer.dispose();
            panel.remove();
        },
    };
}
