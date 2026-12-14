import {Color, Mesh, MeshBasicMaterial, OrthographicCamera, Scene} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {ToneMapping, WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import memorial from './assets/exr/memorial.exr?url';
import {addRange, examplePanel} from './exampleControls';
import {loadExr} from './loadExr';

export async function createExample(canvas: HTMLCanvasElement) {
    const texture = await loadExr(memorial);
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    renderer.toneMapping = ToneMapping.ACESFilmic;
    const scene = new Scene();
    const camera = new OrthographicCamera(-1, 1, 1, -1, 0, 2);
    camera.position.z = 1;
    const ratio = texture.width / texture.height;
    const quad = new Mesh(new PlaneGeometry(1.5 * ratio, 1.5),
        new MeshBasicMaterial(Color.fromHex(0xffffff), texture));
    scene.add(quad);
    const panel = examplePanel(canvas);
    addRange(panel, 'Exposure', 0, 4, 1, value => { renderer.toneMappingExposure = value; });
    return {
        render() {
            const {clientWidth: width, clientHeight: height} = canvas;
            if (!width || !height) return;
            renderer.setSize(width, height, devicePixelRatio);
            const aspect = width / height;
            camera.right = Math.max(aspect, ratio);
            camera.left = -camera.right;
            camera.top = camera.right / aspect;
            camera.bottom = -camera.top;
            camera.updateProjectionMatrix();
            renderer.render(scene, camera);
        },
        dispose() { panel.remove(); texture.dispose(); quad.geometry.dispose(); quad.material.dispose(); renderer.dispose(); },
    };
}
