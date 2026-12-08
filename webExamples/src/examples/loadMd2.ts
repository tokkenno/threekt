import {MD2Loader} from 'threekt/loaders-animation';

export async function loadMd2(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error('Could not load the MD2 asset.');
    return new MD2Loader().parse(new Int8Array(await response.arrayBuffer()));
}
