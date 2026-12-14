import {Color, Float32DataTexture, Mesh, MeshBasicMaterial, Scene} from 'threekt';
import {EXRExporter} from 'threekt/exporters';
import {PlaneGeometry} from 'threekt/geometry';
import {RenderTargetType, ToneMapping, WebGLRenderTarget} from 'threekt/render-gl';
import panorama from './assets/exr/san_giuseppe_bridge_2k.hdr?url';
import {downloadGeometry} from './downloadGeometry';
import {addSelect, examplePanel} from './exampleControls';
import {addHdrSky, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const environment = await loadHdr(panorama);
    const view = orbitExample(canvas, [10, 0, 0], [0, 0, 0], 50, 0.1, 100);
    view.renderer.toneMapping = ToneMapping.ACESFilmic;
    const sky = addHdrSky(view.scene, environment, 60);
    const size = 256;
    const data = new Float32Array(size * size * 4);
    for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
        const u = x / size * 2 - 1, v = y / size * 2 - 1;
        const radius = Math.hypot(u, v);
        const inside = radius < 0.9;
        data.set([
            0.5 + 0.5 * (inside ? Math.sin(u * 30) : 0),
            0.5 + 0.5 * (inside ? Math.sin(v * 30) : 0),
            0.5 + 0.5 * (inside ? Math.cos(u * 30) : 1), 1,
        ], (y * size + x) * 4);
    }
    const texture = new Float32DataTexture(data, size, size);
    const quad = new Mesh(new PlaneGeometry(50, 50), new MeshBasicMaterial(Color.fromHex(0xffffff), texture));
    quad.visible = false;
    view.scene.add(quad);
    const target = new WebGLRenderTarget(1024, 512, RenderTargetType.Float);
    const capture = new Scene();
    addHdrSky(capture, environment, 60);
    const exporter = new EXRExporter();
    const panel = examplePanel(canvas);
    let source = 'render-target', halfFloat = true;
    addSelect(panel, 'Input', {'render-target': 'Render target', 'data-texture': 'Data texture'}, source, value => {
        source = value;
        quad.visible = value === 'data-texture';
        sky.visible = !quad.visible;
        if (quad.visible) view.camera.position.set(0, 0, 70);
        else view.camera.position.set(10, 0, 0);
        view.controls.enabled = !quad.visible;
        view.camera.lookAt(view.controls.target);
    });
    addSelect(panel, 'Precision', {half: 'Half float', full: 'Float'}, 'half', value => { halfFloat = value === 'half'; });
    const output = document.createElement('button');
    output.textContent = 'Export EXR';
    output.onclick = () => {
        let input = texture;
        if (source === 'render-target') {
            const camera = view.camera.clone() as typeof view.camera;
            camera.aspect = target.width / target.height;
            camera.updateProjectionMatrix();
            const pixels = new Float32Array(target.width * target.height * 4);
            view.renderer.setRenderTarget(target);
            try {
                view.renderer.render(capture, camera);
                view.renderer.readRenderTargetPixels(target, 0, 0, target.width, target.height, pixels);
            } finally {
                view.renderer.setRenderTarget(null);
            }
            input = new Float32DataTexture(pixels, target.width, target.height);
        }
        downloadGeometry(exporter.parse(input, halfFloat), source + '.exr');
    };
    panel.append(output);
    return view.frame(undefined, () => { panel.remove(); texture.dispose(); environment.dispose(); target.dispose(); });
}
