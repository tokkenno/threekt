import {AmbientLight, Color, DirectionalLight, Group, InstancedMesh, MeshLambertMaterial, Object3D} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {SSAOPass} from 'threekt/render-gl';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const {scene, camera, renderer, controls} = orbitExample(canvas, [0, 0, 500], [0, 0, 0], 65, 100, 700);
    scene.background = Color.fromHex(0xaaaaaa);
    scene.add(new DirectionalLight(Color.fromHex(0xffffff), 4));
    scene.add(new AmbientLight(Color.fromHex(0xffffff), 1));

    const group = new Group();
    scene.add(group);
    const geometry = new BoxGeometry(10, 10, 10);
    const material = new MeshLambertMaterial();
    const boxes = new InstancedMesh(geometry, material, 100);
    const transform = new Object3D();
    for (let index = 0; index < boxes.count; index++) {
        transform.position.set(Math.random() * 400 - 200, Math.random() * 400 - 200, Math.random() * 400 - 200);
        transform.rotation.set(Math.random(), Math.random(), Math.random());
        transform.scale.setScalar(Math.random() * 10 + 2);
        transform.updateMatrix();
        boxes.setMatrixAt(index, transform.matrix);
        boxes.setColorAt(index, Color.fromHex(Math.floor(Math.random() * 0xffffff)));
    }
    group.add(boxes);

    const pass = new SSAOPass(scene, camera);
    const panel = examplePanel(canvas);
    const modes = {
        composite: SSAOPass.Output.Default,
        occlusion: SSAOPass.Output.SSAO,
        blurred: SSAOPass.Output.Blur,
        depth: SSAOPass.Output.Depth,
        normal: SSAOPass.Output.Normal,
    };
    addSelect(panel, 'Output', {composite: 'Composite', occlusion: 'SSAO', blurred: 'Blurred SSAO', depth: 'Depth', normal: 'Normals'},
        'composite', value => { pass.output = modes[value as keyof typeof modes]; });
    addRange(panel, 'Kernel radius', 0, 32, pass.kernelRadius, value => { pass.kernelRadius = value; }, 0.1);
    addRange(panel, 'Minimum distance', 0.001, 0.02, pass.minDistance, value => { pass.minDistance = value; }, 0.001);
    addRange(panel, 'Maximum distance', 0.01, 0.3, pass.maxDistance, value => { pass.maxDistance = value; }, 0.005);
    addToggle(panel, 'Enabled', true, enabled => { pass.enabled = enabled; });

    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            group.rotation.set(seconds * 0.2, seconds * 0.1, 0);
            pass.setSize(canvas.width, canvas.height);
            pass.render(renderer);
        },
        dispose() {
            panel.remove();
            controls.dispose();
            pass.dispose();
            geometry.dispose();
            material.dispose();
            boxes.dispose();
            renderer.dispose();
        },
    };
}
