import {GLTFLoader, type MeshoptDecoder, preloadMeshoptDecoder} from 'threekt/loaders-gltf';
import {KTX2Loader, preloadBasisTranscoder} from 'threekt/loaders-textures';

export async function loadCompressedGltf(url: string) {
    const [response, meshopt] = await Promise.all([
        fetch(url),
        new Promise<MeshoptDecoder>((ready, reject) => preloadMeshoptDecoder(ready, message => reject(new Error(message)))),
        new Promise<void>((ready, reject) => preloadBasisTranscoder(ready, message => reject(new Error(message)))),
    ]);
    if (!response.ok) throw new Error('Could not load the compressed model.');
    const loader = new GLTFLoader().setMeshoptDecoder(meshopt).setKTX2Loader(new KTX2Loader());
    return loader.parse(new Int8Array(await response.arrayBuffer()));
}
