export default async function createDecoder() {
    const [{default: createBasis}, response] = await Promise.all([
        import('./basis_transcoder.mjs'),
        fetch(new URL('./basis_transcoder.wasm', import.meta.url)),
    ]);
    if (!response.ok) throw new Error('Could not load the Basis Universal decoder.');
    const module = await createBasis({wasmBinary: await response.arrayBuffer()});
    module.initializeBasis();
    return module;
}
