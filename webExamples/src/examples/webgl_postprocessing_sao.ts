import {AmbientLight, Color, Group, InstancedMesh, MeshStandardMaterial, Object3D, PointLight} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {SAOPass} from 'threekt/render-gl';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const {scene, camera, renderer, controls} = orbitExample(canvas, [0, 0, 7], [0, 0, 0], 65, 3, 10);
    for (const [tint, x, y] of [[0xefffef, -10, -10], [0xffefef, -10, 10], [0xefefff, 10, -10]]) {
        const light = new PointLight(Color.fromHex(tint), 500);
        light.position.set(x, y, 10);
        scene.add(light);
    }
    scene.add(new AmbientLight(Color.fromHex(0xffffff), 0.2));
    const geometry = new SphereGeometry(3, 48, 24);
    const material = new MeshStandardMaterial();
    material.roughness = 0.5;
    material.metalness = 0;
    const spheres = new InstancedMesh(geometry, material, 120);
    const transform = new Object3D();
    for (let index = 0; index < spheres.count; index++) {
        transform.position.set(Math.random() * 4 - 2, Math.random() * 4 - 2, Math.random() * 4 - 2);
        transform.rotation.set(Math.random(), Math.random(), Math.random());
        transform.scale.setScalar(Math.random() * 0.2 + 0.05);
        transform.updateMatrix();
        spheres.setMatrixAt(index, transform.matrix);
        spheres.setColorAt(index, new Color(0, 0, 0).setHSL(Math.random(), 1, 0.3));
    }
    const group = new Group();
    group.add(spheres);
    scene.add(group);

    const pass = new SAOPass(scene, camera);
    const panel = examplePanel(canvas);
    const modes = {composite: SAOPass.Output.Default, obscurance: SAOPass.Output.SAO, normal: SAOPass.Output.Normal};
    addSelect(panel, 'Output', {composite: 'Composite', obscurance: 'SAO', normal: 'Normals'}, 'composite',
        value => { pass.output = modes[value as keyof typeof modes]; });
    addRange(panel, 'Bias', -1, 1, pass.saoBias, value => { pass.saoBias = value; });
    addRange(panel, 'Intensity', 0, 1, pass.saoIntensity, value => { pass.saoIntensity = value; });
    addRange(panel, 'Scale', 0, 10, pass.saoScale, value => { pass.saoScale = value; });
    addRange(panel, 'Kernel radius', 1, 100, pass.saoKernelRadius, value => { pass.saoKernelRadius = value; }, 1);
    addRange(panel, 'Minimum resolution', 0, 1, pass.saoMinResolution, value => { pass.saoMinResolution = value; });
    addToggle(panel, 'Blur', pass.saoBlur, value => { pass.saoBlur = value; });
    addRange(panel, 'Blur radius', 0, 200, pass.saoBlurRadius, value => { pass.saoBlurRadius = value; }, 1);
    addRange(panel, 'Blur standard deviation', 0.5, 150, pass.saoBlurStdDev, value => { pass.saoBlurStdDev = value; }, 0.5);
    addRange(panel, 'Blur depth cutoff', 0, 0.1, pass.saoBlurDepthCutoff, value => { pass.saoBlurDepthCutoff = value; }, .001);
    addToggle(panel, 'Enabled', pass.enabled, value => { pass.enabled = value; });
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
            spheres.dispose();
            renderer.dispose();
        },
    };
}
