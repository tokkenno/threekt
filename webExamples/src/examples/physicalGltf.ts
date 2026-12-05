import {Color, ColorSpace, Group, Mesh, MeshPhysicalMaterial, Side, Wrapping} from 'threekt';
import {loadExampleGlb, loadGlbImage} from './exampleGlb';
import {type ExampleGltf, readExampleGltfGeometry} from './readExampleGltf';

type RGB = [number, number, number];
type TextureInfo = { index: number; scale?: number; strength?: number; extensions?: {
    KHR_texture_transform?: { offset?: [number, number]; scale?: [number, number]; rotation?: number };
} };
type PhysicalMaterial = {
    name: string;
    pbrMetallicRoughness?: {
        baseColorFactor?: [number, number, number, number];
        baseColorTexture?: TextureInfo;
        metallicRoughnessTexture?: TextureInfo;
        metallicFactor?: number;
        roughnessFactor?: number;
    };
    doubleSided?: boolean;
    alphaMode?: string;
    alphaCutoff?: number;
    normalTexture?: TextureInfo;
    occlusionTexture?: TextureInfo;
    emissiveFactor?: RGB;
    emissiveTexture?: TextureInfo;
    extensions?: Record<string, Record<string, number | RGB | TextureInfo>>;
};
type PhysicalGltf = ExampleGltf & {
    scene?: number;
    scenes: { nodes: number[] }[];
    images?: { bufferView: number; mimeType: string }[];
    textures?: { source: number; sampler?: number }[];
    samplers?: { wrapS?: number; wrapT?: number }[];
};

// This reader is limited to the attributes and extensions of the sample assets using it.
export async function loadPhysicalGltf(url: string) {
    const glb = await loadExampleGlb<PhysicalGltf>(url);
    const { json } = glb;
    const cache = new Map<string, ReturnType<typeof loadGlbImage>>();
    async function texture(info: TextureInfo | undefined, color = false) {
        if (!info) return null;
        const key = JSON.stringify([info, color]);
        const found = cache.get(key);
        if (found) return found;
        const description = json.textures![info.index];
        const promise = loadGlbImage(glb, json.images![description.source]).then(result => {
            result.colorSpace = color ? ColorSpace.SRGB : ColorSpace.None;
            const sampler = json.samplers?.[description.sampler ?? -1];
            const wrap = (value?: number) => value === 33071 ? Wrapping.ClampToEdge : value === 33648 ? Wrapping.MirroredRepeat : Wrapping.Repeat;
            result.wrapS = wrap(sampler?.wrapS);
            result.wrapT = wrap(sampler?.wrapT);
            const transform = info.extensions?.KHR_texture_transform;
            if (transform?.offset) result.offset.set(...transform.offset);
            if (transform?.scale) result.repeat.set(...transform.scale);
            if (transform?.rotation) result.rotation = transform.rotation;
            return result;
        });
        cache.set(key, promise);
        return promise;
    }
    const materials = await Promise.all((json.materials as PhysicalMaterial[]).map(async source => {
        const pbr = source.pbrMetallicRoughness;
        const [r, g, b, alpha] = pbr?.baseColorFactor ?? [1, 1, 1, 1];
        const material = new MeshPhysicalMaterial(new Color(r, g, b));
        material.opacity = alpha;
        material.metalness = pbr?.metallicFactor ?? 1;
        material.roughness = pbr?.roughnessFactor ?? 1;
        if (source.doubleSided) material.side = Side.Double;
        if (source.alphaMode === 'BLEND') material.transparent = true;
        if (source.alphaMode === 'MASK') material.alphaTest = source.alphaCutoff ?? 0.5;
        if (source.emissiveFactor) material.emissive.set(...source.emissiveFactor);
        material.normalScale.setScalar(source.normalTexture?.scale ?? 1);
        material.aoMapIntensity = source.occlusionTexture?.strength ?? 1;
        [material.map, material.metalnessMap, material.normalMap, material.aoMap, material.emissiveMap] = await Promise.all([
            texture(pbr?.baseColorTexture, true), texture(pbr?.metallicRoughnessTexture),
            texture(source.normalTexture), texture(source.occlusionTexture), texture(source.emissiveTexture, true),
        ]);
        material.roughnessMap = material.metalnessMap;

        const ext = (name: string) => source.extensions?.[`KHR_materials_${name}`];
        const number = (group: string, field: string, fallback: number) => ext(group)?.[field] as number | undefined ?? fallback;
        const map = (group: string, field: string, color = false) => texture(ext(group)?.[field] as TextureInfo | undefined, color);
        material.transmission = number('transmission', 'transmissionFactor', 0);
        material.thickness = number('volume', 'thicknessFactor', 0);
        material.attenuationDistance = number('volume', 'attenuationDistance', Infinity);
        const attenuation = ext('volume')?.attenuationColor as RGB | undefined;
        if (attenuation) material.attenuationColor.set(...attenuation);
        material.ior = number('ior', 'ior', 1.5);
        material.dispersion = number('dispersion', 'dispersion', 0);
        material.iridescence = number('iridescence', 'iridescenceFactor', 0);
        material.iridescenceIOR = number('iridescence', 'iridescenceIor', 1.3);
        material.iridescenceThicknessMinimum = number('iridescence', 'iridescenceThicknessMinimum', 100);
        material.iridescenceThicknessMaximum = number('iridescence', 'iridescenceThicknessMaximum', 400);
        material.sheen = ext('sheen') ? 1 : 0;
        material.sheenRoughness = number('sheen', 'sheenRoughnessFactor', 0);
        const sheenColor = ext('sheen')?.sheenColorFactor as RGB | undefined;
        if (sheenColor) material.sheenColor.set(...sheenColor);
        material.anisotropy = number('anisotropy', 'anisotropyStrength', 0);
        material.anisotropyRotation = number('anisotropy', 'anisotropyRotation', 0);
        material.clearcoat = number('clearcoat', 'clearcoatFactor', 0);
        material.clearcoatRoughness = number('clearcoat', 'clearcoatRoughnessFactor', 0);
        material.emissiveIntensity = number('emissive_strength', 'emissiveStrength', 1);
        [
            material.transmissionMap, material.thicknessMap, material.iridescenceMap, material.iridescenceThicknessMap,
            material.sheenColorMap, material.sheenRoughnessMap, material.anisotropyMap, material.clearcoatMap,
            material.clearcoatRoughnessMap, material.clearcoatNormalMap,
        ] = await Promise.all([
            map('transmission', 'transmissionTexture'), map('volume', 'thicknessTexture'),
            map('iridescence', 'iridescenceTexture'), map('iridescence', 'iridescenceThicknessTexture'),
            map('sheen', 'sheenColorTexture', true), map('sheen', 'sheenRoughnessTexture'),
            map('anisotropy', 'anisotropyTexture'), map('clearcoat', 'clearcoatTexture'),
            map('clearcoat', 'clearcoatRoughnessTexture'), map('clearcoat', 'clearcoatNormalTexture'),
        ]);
        return material;
    }));

    function buildNode(index: number) {
        const node = json.nodes[index];
        const group = new Group();
        group.name = node.name ?? '';
        if (node.matrix) {
            group.matrixAutoUpdate = false;
            group.matrix.fromArray(new Float64Array(node.matrix));
        }
        if (node.translation) group.position.set(...node.translation);
        if (node.rotation) group.quaternion.set(...node.rotation);
        if (node.scale) group.scale.set(...node.scale);
        if (node.mesh !== undefined) {
            const meshIndex = node.mesh;
            json.meshes[meshIndex].primitives.forEach((primitive, i) => {
                const geometry = readExampleGltfGeometry(json, glb.buffer, meshIndex, glb.start, i);
                const material = materials[primitive.material ?? -1] ?? new MeshPhysicalMaterial();
                group.add(new Mesh(geometry, material));
            });
        }
        for (const child of node.children ?? []) group.add(buildNode(child));
        return group;
    }
    const model = new Group();
    for (const root of json.scenes[json.scene ?? 0].nodes) model.add(buildNode(root));
    return { model, materials };
}
