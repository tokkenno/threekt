import {AmbientLight, Color, Mesh, MeshStandardMaterial, PointLight} from 'threekt';
import {preloadSimplifyModifier, type SimplifyModifier} from 'threekt/modifiers';
import {GLTFLoader} from 'threekt/loaders-gltf';
import source from './assets/simplify/LeePerrySmith.glb?url';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [response, modifier] = await Promise.all([
        fetch(source),
        new Promise<SimplifyModifier>((ready, reject) => preloadSimplifyModifier(ready, message => reject(new Error(message)))),
    ]);
    if (!response.ok) throw new Error('Could not load Lee Perry-Smith’s scan.');
    const model = new GLTFLoader().parse(new Int8Array(await response.arrayBuffer()));
    const mesh = model.scene.children.asJsReadonlyArrayView().find(object => object instanceof Mesh) as Mesh | undefined;
    if (!mesh || !(mesh.material instanceof MeshStandardMaterial)) throw new Error('The model has no mesh.');
    const view = orbitExample(canvas, [0, 0, 15], [0, 0, 0], 40, 1, 1000);
    view.controls.enableZoom = view.controls.enablePan = false;
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 0.6));
    view.camera.add(new PointLight(Color.fromHex(0xffffff), 400));
    view.scene.add(view.camera);

    const original = mesh.geometry;
    mesh.position.x = -3;
    mesh.rotation.y = Math.PI / 2;
    view.scene.add(mesh);
    const material = new MeshStandardMaterial();
    material.deserialize(mesh.material.serialize());
    material.flatShading = true;
    const reduced = new Mesh(original, material);
    reduced.position.x = 3;
    reduced.rotation.y = -Math.PI / 2;
    view.scene.add(reduced);

    const panel = examplePanel(canvas);
    const stats = document.createElement('output');
    const count = original.getAttribute('position')!.count;
    function simplify(ratio: number) {
        const previous = reduced.geometry;
        reduced.geometry = modifier.modify(original, Math.floor(count * (1 - ratio)));
        if (previous !== original) previous.dispose();
        stats.value = `${reduced.geometry.getAttribute('position')!.count} / ${count} vertices`;
    }
    addRange(panel, 'Vertex ratio', 0.01, 1, 0.125, simplify);
    panel.append(stats);
    simplify(0.125);
    return view.frame(undefined, () => {
        panel.remove();
        reduced.geometry.dispose();
        material.dispose();
        original.dispose();
        mesh.material.dispose();
    });
}
