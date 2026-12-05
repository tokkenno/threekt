import {ColorSpace, Mesh, MeshStandardMaterial, Wrapping} from 'threekt';
import {Matrix4} from 'threekt/math';
import {ToneMapping} from 'threekt/render-gl';
import quarry from './assets/hdr/quarry_01_1k.hdr?url';
import {addSelect, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular, loadHdr} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import {type ExampleGltf, readExampleGltfGeometry} from './readExampleGltf';

const assets = import.meta.glob('./assets/gltf-variants/*', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;
const asset = (file: string) => assets[`./assets/gltf-variants/${file}`];
type Shoe = Omit<ExampleGltf, 'materials' | 'meshes'> & {
    buffers: { uri: string }[];
    images: { uri: string }[];
    textures: { source: number }[];
    materials: (ExampleGltf['materials'][number] & {
        pbrMetallicRoughness: { baseColorTexture: { index: number }; metallicRoughnessTexture: { index: number } };
        normalTexture: { index: number }; occlusionTexture: { index: number };
    })[];
    extensions: { KHR_materials_variants: { variants: { name: string }[] } };
    meshes: { name: string; primitives: (ExampleGltf['meshes'][number]['primitives'][number] & {
        extensions: { KHR_materials_variants: { mappings: { material: number; variants: number[] }[] } };
    })[] }[];
};

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(asset('MaterialsVariantsShoe.gltf'));
    if (!response.ok) throw new Error(`Could not load the shoe (HTTP ${response.status}).`);
    const gltf: Shoe = await response.json();
    const [binary, images, environment] = await Promise.all([
        fetch(asset(gltf.buffers[0].uri)).then(result => {
            if (!result.ok) throw new Error(`Could not load the shoe geometry (HTTP ${result.status}).`);
            return result.arrayBuffer();
        }),
        Promise.all(gltf.images.map(image => loadImageTexture(asset(image.uri)))),
        loadHdr(quarry),
    ]);
    const texture = (index: number, isColor = false) => {
        const image = images[gltf.textures[index].source];
        image.colorSpace = isColor ? ColorSpace.SRGB : ColorSpace.None;
        image.flipY = false;
        image.wrapS = image.wrapT = Wrapping.Repeat;
        return image;
    };
    const materials = gltf.materials.map(source => {
        const material = new MeshStandardMaterial();
        material.map = texture(source.pbrMetallicRoughness.baseColorTexture.index, true);
        material.metalnessMap = material.roughnessMap = texture(source.pbrMetallicRoughness.metallicRoughnessTexture.index);
        material.normalMap = texture(source.normalTexture.index);
        material.aoMap = texture(source.occlusionTexture.index);
        material.metalness = material.roughness = 1;
        return material;
    });
    const primitive = gltf.meshes[0].primitives[0];
    const original = materials[primitive.material ?? 0];
    const shoe = new Mesh(readExampleGltfGeometry(gltf, binary, 0), original);
    shoe.matrixAutoUpdate = false;
    shoe.matrix.makeScale(10, 10, 10);
    const root = gltf.nodes.find(node => node.matrix);
    if (root?.matrix) shoe.matrix.multiply(new Matrix4().fromArray(new Float64Array(root.matrix)));

    const view = orbitExample(canvas, [2.5, 1.5, 3], [0, 0.5, -0.2], 45, 0.25, 20);
    view.controls.minDistance = 2;
    view.controls.maxDistance = 10;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(environment);
    addHdrSky(view.scene, environment, 15);
    view.scene.add(shoe);

    const mappings = primitive.extensions.KHR_materials_variants.mappings;
    const variants = gltf.extensions.KHR_materials_variants.variants;
    const panel = examplePanel(canvas);
    function select(name: string) {
        const index = variants.findIndex(variant => variant.name === name);
        const match = mappings.find(mapping => mapping.variants.includes(index));
        shoe.material = match ? materials[match.material] : original;
    }
    select('midnight');
    addSelect(panel, 'Variant', Object.fromEntries(variants.map(({ name }) => [name, name])), 'midnight', select);
    return view.frame(undefined, () => panel.remove());
}
