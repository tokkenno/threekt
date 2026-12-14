import {
  Color,
  CompressedTexture,
  CubeTexture,
  DirectionalLight,
  HemisphereLight,
  type Material,
  Mesh,
  type Texture
} from 'threekt';
import {BoxGeometry, TorusGeometry} from 'threekt/geometry';
import {orbitExample} from './orbitExample';

const assets = import.meta.glob('./assets/compressed/*', {query: '?url', import: 'default', eager: true}) as Record<string, string>;

export async function compressedTextureGallery(
    canvas: HTMLCanvasElement,
    files: string[],
    parse: (bytes: Int8Array) => Texture | null | undefined,
    material: (texture: Texture, file: string) => Material,
) {
    const view = orbitExample(canvas, [0, 0, 21], [0, 0, 0], 50, 0.1, 100);
    view.scene.background = Color.fromHex(0x282b32);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x45495d), 2));
    const key = new DirectionalLight(Color.fromHex(0xffffff), 3);
    key.position.set(1, 4, 3);
    view.scene.add(key);
    const decoded = await Promise.all(files.map(async file => {
        const response = await fetch(assets['./assets/compressed/' + file]);
        if (!response.ok) throw new Error('Could not load ' + file);
        const texture = parse(new Int8Array(await response.arrayBuffer()));
        if (!texture) throw new Error('Could not decode ' + file);
        const sample = texture instanceof CubeTexture ? texture.images[0] : texture;
        return {file, texture, supported: !(sample instanceof CompressedTexture) ||
            view.renderer.capabilities.supportsCompressedTexture(sample.format)};
    }));
    const supported = decoded.filter(item => item.supported);
    if (!supported.length) throw new Error('This WebGL context does not support the sample texture formats.');
    const box = new BoxGeometry(1.7, 1.7, 1.7);
    const torus = new TorusGeometry(0.8, 0.32, 24, 48);
    const columns = Math.min(5, supported.length);
    const rows = Math.ceil(supported.length / columns);
    const meshes = supported.map(({file, texture}, i) => {
        const mesh = new Mesh(texture instanceof CubeTexture ? torus : box, material(texture, file));
        const row = Math.floor(i / columns);
        const inRow = Math.min(columns, supported.length - row * columns);
        mesh.position.set((i % columns - (inRow - 1) / 2) * 2.8, ((rows - 1) / 2 - row) * 2.8, 0);
        view.scene.add(mesh);
        return mesh;
    });
    return view.frame(seconds => {
        for (const mesh of meshes) mesh.rotation.set(0.35 + seconds * 0.45, 0.5 + seconds * 0.6, 0);
    }, () => {
        box.dispose();
        torus.dispose();
        for (const {texture} of decoded) {
            if (texture instanceof CubeTexture) texture.images.forEach(face => face.dispose());
            texture.dispose();
        }
        for (const mesh of meshes) mesh.material.dispose();
    });
}
