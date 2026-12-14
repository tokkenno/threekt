import {EXRLoader} from 'threekt/loaders-textures';

export async function loadExr(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error('Could not load the OpenEXR image.');
    return new EXRLoader().parse(new Int8Array(await response.arrayBuffer()));
}
