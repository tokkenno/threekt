import {Mesh, MeshBasicMaterial, OrthographicCamera, Scene} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {ToneMapping, WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import memorial from './assets/hdr/memorial.hdr?url';
import {addRange, examplePanel} from './exampleControls';
import {loadHdr} from './hdrEnvironments';

export async function createExample(canvas: HTMLCanvasElement) {
    const texture = await loadHdr(memorial);
    const scene = new Scene();
    const camera = new OrthographicCamera(-1, 1, 1, -1, 0, 2);
    camera.position.z = 1;
    const material = new MeshBasicMaterial();
    material.map = texture;
    scene.add(new Mesh(new PlaneGeometry(1.5 * texture.width / texture.height, 1.5), material));
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    renderer.toneMapping = ToneMapping.Neutral;
    const panel = examplePanel(canvas);
    addRange(panel, 'Exposure', 0, 4, 1, value => { renderer.toneMappingExposure = value; });
    return {
        render() {
            if (!canvas.clientHeight) return;
            const aspect = canvas.clientWidth / canvas.clientHeight;
            camera.left = -aspect;
            camera.right = aspect;
            camera.updateProjectionMatrix();
            renderer.setSize(canvas.clientWidth, canvas.clientHeight, window.devicePixelRatio);
            renderer.render(scene, camera);
        },
        dispose() { panel.remove(); renderer.dispose(); },
    };
}
