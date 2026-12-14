import {Color, CompressedTexture, Mesh, MeshBasicMaterial} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {KTX2Loader, preloadBasisTranscoder} from 'threekt/loaders-textures';
import {addSelect, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

const sources = import.meta.glob('./assets/ktx2/*.ktx2', {query: '?url', import: 'default', eager: true}) as Record<string, string>;

export async function createExample(canvas: HTMLCanvasElement) {
    await new Promise<void>((ready, reject) => preloadBasisTranscoder(ready, message => reject(new Error(message))));
    const loader = new KTX2Loader();
    const view = orbitExample(canvas, [0, 0, 7.5]);
    view.scene.background = Color.fromHex(0x282b32);
    const geometry = new PlaneGeometry(1.25, 1.25);
    const textures = await Promise.all(Object.entries(sources).map(async ([name, url]) => {
        const response = await fetch(url);
        if (!response.ok) throw new Error('Could not load ' + name);
        const texture = loader.parse(new Int8Array(await response.arrayBuffer()));
        return {name: name.slice(name.lastIndexOf('/') + 1), texture};
    }));

    const groups = [
        {key: 'raw', label: 'Raw pixels', match: /rgba|rgb9|r11/},
        {key: 'native', label: 'GPU blocks', match: /astc|etc1\.|etc2\.|bc[13457]/},
        {key: 'basis', label: 'Basis Universal', match: /etc1s|uastc/},
    ];
    const panel = examplePanel(canvas);
    const status = document.createElement('span');
    const meshes: Mesh[] = [];
    function show(key: string) {
        for (const mesh of meshes) { view.scene.remove(mesh); mesh.material.dispose(); }
        meshes.length = 0;
        const group = groups.find(candidate => candidate.key === key)!;
        const samples = textures.filter(({name, texture}) => group.match.test(name) &&
            (!(texture instanceof CompressedTexture) || view.renderer.capabilities.supportsCompressedTexture(texture.format)));
        const columns = Math.min(4, samples.length);
        const rows = Math.ceil(samples.length / columns);
        for (const [i, {texture}] of samples.entries()) {
            const mesh = new Mesh(geometry, new MeshBasicMaterial(Color.fromHex(0xffffff), texture));
            mesh.position.set(
                (i % columns - (columns - 1) / 2) * 1.5,
                ((rows - 1) / 2 - Math.floor(i / columns)) * 1.5, 0,
            );
            view.scene.add(mesh);
            meshes.push(mesh);
        }
        status.textContent = samples.map(sample => sample.name).join(' · ');
    }
    addSelect(panel, 'KTX2 format group', Object.fromEntries(groups.map(group => [group.key, group.label])), 'raw', show);
    panel.append(status);
    show('raw');
    return view.frame(undefined, () => {
        panel.remove();
        geometry.dispose();
        for (const mesh of meshes) mesh.material.dispose();
        for (const {texture} of textures) texture.dispose();
    });
}
