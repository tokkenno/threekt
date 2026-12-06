import {DRACOLoader, GLTFLoader, GLTFResource} from 'threekt/loaders-gltf';

const draco = new DRACOLoader();
const loader = new GLTFLoader().setDRACOLoader(draco);

export async function loadGltf(url: string, resolve?: (uri: string) => string, init?: RequestInit) {
    async function read(source: string) {
        const response = await fetch(source, init);
        if (!response.ok) throw new Error(`Could not load glTF resource (HTTP ${response.status}).`);
        return new Int8Array(await response.arrayBuffer());
    }
    const model = await read(url);
    const resources = await Promise.all(loader.getResourceUris(model).map(async uri => new GLTFResource(uri,
        await read(resolve ? resolve(uri) : new URL(uri, new URL(url, location.href)).href))));
    const gltf = loader.parse(model, resources);
    if (gltf.usesDraco) {
        await new Promise<void>((ready, reject) => draco.preload(ready, message => reject(new Error(message))));
    }
    return gltf;
}
