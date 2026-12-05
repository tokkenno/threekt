import {ColorSpace, InstancedMesh, MeshStandardMaterial, Object3D} from 'threekt';
import {ToneMapping} from 'threekt/render-gl';
import documentUrl from './assets/damaged-helmet/glTF-instancing/DamagedHelmetGpuInstancing.gltf?url';
import palace from './assets/hdr/royal_esplanade_2k.hdr.jpg?url';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import {type ExampleGltf, readExampleGltfGeometry} from './readExampleGltf';

const assets = import.meta.glob('./assets/damaged-helmet/{glTF,glTF-instancing}/*', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;
type InstancingGltf = ExampleGltf & {
    buffers: { uri: string }[];
    bufferViews: (ExampleGltf['bufferViews'][number] & { buffer: number })[];
    images: { uri: string }[];
    nodes: (ExampleGltf['nodes'][number] & {
        extensions: { EXT_mesh_gpu_instancing: { attributes: { TRANSLATION: number; ROTATION: number; SCALE: number } } };
    })[];
};

export async function createExample(canvas: HTMLCanvasElement) {
    const resolve = (uri: string) => assets[uri.startsWith('../') ? `./assets/damaged-helmet/${uri.slice(3)}` : `./assets/damaged-helmet/glTF-instancing/${uri}`];
    const response = await fetch(documentUrl);
    const gltf: InstancingGltf = await response.json();
    const [buffers, images, sky] = await Promise.all([
        Promise.all(gltf.buffers.map(async buffer => (await fetch(resolve(buffer.uri))).arrayBuffer())),
        Promise.all(gltf.images.map(image => loadImageTexture(resolve(image.uri)))),
        loadImageTexture(palace),
    ]);
    images.forEach((texture, index) => {
        texture.flipY = false;
        if (index !== 0 && index !== 2) texture.colorSpace = ColorSpace.None;
    });
    const [base, metallic, emissive, occlusion, normal] = images;
    const surface = new MeshStandardMaterial();
    surface.map = base;
    surface.roughnessMap = surface.metalnessMap = metallic;
    surface.emissiveMap = emissive;
    surface.emissive.set(1, 1, 1);
    surface.aoMap = occlusion;
    surface.normalMap = normal;
    surface.roughness = surface.metalness = 1;
    const node = gltf.nodes[0];
    const { TRANSLATION, ROTATION, SCALE } = node.extensions.EXT_mesh_gpu_instancing.attributes;
    const read = (index: number, components: number) => {
        const accessor = gltf.accessors[index];
        const view = gltf.bufferViews[accessor.bufferView];
        return new Float32Array(buffers[view.buffer], (view.byteOffset ?? 0) + (accessor.byteOffset ?? 0), accessor.count * components);
    };
    const position = read(TRANSLATION, 3), rotation = read(ROTATION, 4), scale = read(SCALE, 3);
    const geometry = readExampleGltfGeometry(gltf, buffers[0], node.mesh);
    const mesh = new InstancedMesh(geometry, surface, gltf.accessors[TRANSLATION].count);
    mesh.quaternion.set(...node.rotation);
    const transform = new Object3D();
    for (let i = 0; i < mesh.count; i++) {
        transform.position.fromArray(new Float64Array(position.subarray(i * 3, i * 3 + 3)));
        transform.quaternion.set(rotation[i * 4], rotation[i * 4 + 1], rotation[i * 4 + 2], rotation[i * 4 + 3]);
        transform.scale.set(scale[i * 3], scale[i * 3 + 1], scale[i * 3 + 2]);
        transform.updateMatrix();
        mesh.setMatrixAt(i, transform.matrix);
    }
    mesh.instanceMatrix.markUpdated();
    const view = orbitExample(canvas, [-0.9, 0.41, -0.89], [0, 0.25, 0], 45, 0.25, 20);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(sky);
    addHdrSky(view.scene, sky, 15);
    view.scene.add(mesh);
    return view.frame();
}
