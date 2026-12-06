import {BufferGeometry, Float32BufferAttribute, Uint16BufferAttribute, Uint32BufferAttribute} from 'threekt';
import {AnimationClip, Interpolation, NumberKeyframeTrack} from 'threekt/animation';

// The bundled assets use float attributes and 16- or 32-bit indices in one buffer.
export type ExampleGltf = {
    accessors: { bufferView: number; byteOffset?: number; count: number; componentType: number; type: string }[];
    bufferViews: { byteOffset?: number; byteStride?: number; byteLength?: number }[];
    meshes: { name: string; primitives: {
        attributes: { POSITION: number; NORMAL?: number; TEXCOORD_0?: number; TANGENT?: number; COLOR_0?: number };
        indices: number;
        material?: number;
        targets?: { POSITION: number; NORMAL?: number }[];
    }[] }[];
    nodes: { mesh: number; name: string; rotation: [number, number, number, number]; scale: [number, number, number];
        children?: number[]; matrix?: number[]; translation?: [number, number, number] }[];
    materials: { pbrMetallicRoughness: { baseColorFactor?: [number, number, number, number]; metallicFactor?: number; roughnessFactor?: number };
        doubleSided?: boolean; alphaMode?: string; emissiveFactor?: [number, number, number] }[];
};

export function readExampleGltfGeometry(document: ExampleGltf, binary: ArrayBuffer, meshIndex: number, start = 0, primitiveIndex = 0) {
    const primitive = document.meshes[meshIndex].primitives[primitiveIndex];
    const offset = (accessor: ExampleGltf['accessors'][number]) =>
        start + (document.bufferViews[accessor.bufferView].byteOffset ?? 0) + (accessor.byteOffset ?? 0);
    const readVector = (index: number, size = 3) => {
        const accessor = document.accessors[index];
        if (accessor.type !== `VEC${size}` || accessor.componentType !== 5126) throw new Error(`Expected a glTF float VEC${size}.`);
        const stride = document.bufferViews[accessor.bufferView].byteStride ?? size * 4;
        const start = offset(accessor);
        if (stride === size * 4) return new Float32BufferAttribute(new Float32Array(binary, start, accessor.count * size), size);
        const source = new DataView(binary, start);
        const values = new Float32Array(accessor.count * size);
        for (let i = 0; i < accessor.count; i++) {
            for (let component = 0; component < size; component++) values[i * size + component] =
                source.getFloat32(i * stride + component * 4, true);
        }
        return new Float32BufferAttribute(values, size);
    };
    const geometry = new BufferGeometry().setAttribute('position', readVector(primitive.attributes.POSITION));
    const index = document.accessors[primitive.indices];
    if (index.componentType === 5123) {
        geometry.setIndex(new Uint16BufferAttribute(new Int16Array(binary, offset(index), index.count), 1));
    } else if (index.componentType === 5125) {
        geometry.setIndex(new Uint32BufferAttribute(new Int32Array(binary, offset(index), index.count), 1));
    } else throw new Error('Expected glTF unsigned short or unsigned int indices.');
    if (primitive.attributes.NORMAL !== undefined) geometry.setAttribute('normal', readVector(primitive.attributes.NORMAL));
    else geometry.computeVertexNormals();
    if (primitive.attributes.TEXCOORD_0 !== undefined) geometry.setAttribute('uv', readVector(primitive.attributes.TEXCOORD_0, 2));
    if (primitive.attributes.TANGENT !== undefined) geometry.setAttribute('tangent', readVector(primitive.attributes.TANGENT, 4));
    if (primitive.attributes.COLOR_0 !== undefined) {
        const index = primitive.attributes.COLOR_0;
        geometry.setAttribute('color', readVector(index, document.accessors[index].type === 'VEC4' ? 4 : 3));
    }
    if (primitive.targets) {
        geometry.morphTargetsRelative = true;
        geometry.setMorphAttribute('position', primitive.targets.map(target => readVector(target.POSITION)));
        if (primitive.targets.every(target => target.NORMAL !== undefined)) {
            geometry.setMorphAttribute('normal', primitive.targets.map(target => readVector(target.NORMAL!)));
        }
    }
    return geometry;
}

/** A glTF `animations` entry. Only `weights` channels with float accessors are read by {@link readExampleGltfAnimation}. */
export type ExampleGltfAnimation = {
    name?: string;
    samplers: { input: number; output: number; interpolation?: 'LINEAR' | 'STEP' | 'CUBICSPLINE' }[];
    channels: { sampler: number; target: { node?: number; path: 'translation' | 'rotation' | 'scale' | 'weights' } }[];
};

export type ExampleGltfWithAnimations = ExampleGltf & { animations?: ExampleGltfAnimation[] };

/**
 * Reads glTF animation [animationIndex] into an {@link AnimationClip}, as upstream `GLTFLoader.loadAnimation()` does
 * for morph target weights: each `weights` channel becomes a `NumberKeyframeTrack` on
 * `<targetName>.morphTargetInfluences` whose values hold one influence per morph target and keyframe.
 * `targetName(node)` returns the name or uuid of the object created for that node, so that `PropertyBinding` can find it.
 * The clip duration is computed from the tracks.
 *
 * Channels without a target node are skipped.
 *
 * @throws Error for channels that animate other paths, non-float accessors or `CUBICSPLINE` samplers, which the
 * bundled assets do not use.
 */
export function readExampleGltfAnimation(document: ExampleGltfWithAnimations, binary: ArrayBuffer, animationIndex: number,
                                         targetName: (node: number) => string, start = 0) {
    const animation = document.animations?.[animationIndex];
    if (!animation) throw new Error(`The glTF has no animation ${animationIndex}.`);
    const readScalars = (index: number) => {
        const accessor = document.accessors[index];
        if (accessor.type !== 'SCALAR' || accessor.componentType !== 5126) throw new Error('Expected a glTF float SCALAR accessor.');
        const view = document.bufferViews[accessor.bufferView];
        const offset = start + (view.byteOffset ?? 0) + (accessor.byteOffset ?? 0);
        // Keyframe tracks store doubles, so widen the float accessor into a copy.
        return Float64Array.from(new Float32Array(binary, offset, accessor.count));
    };
    const tracks: NumberKeyframeTrack[] = [];
    for (const channel of animation.channels) {
        const sampler = animation.samplers[channel.sampler];
        // Upstream GLTFLoader skips channels without a target node (for example, those of unsupported extensions).
        if (channel.target.node === undefined) continue;
        if (channel.target.path !== 'weights') throw new Error(`Unsupported glTF animation path "${channel.target.path}".`);
        if (sampler.interpolation === 'CUBICSPLINE') throw new Error('Unsupported glTF CUBICSPLINE interpolation.');
        const interpolation = sampler.interpolation === 'STEP' ? Interpolation.Discrete : Interpolation.Linear;
        tracks.push(new NumberKeyframeTrack(`${targetName(channel.target.node)}.morphTargetInfluences`,
            readScalars(sampler.input), readScalars(sampler.output), interpolation));
    }
    // An empty name also falls back to the index, as upstream does.
    return new AnimationClip(animation.name || `animation_${animationIndex}`, -1, tracks);
}
