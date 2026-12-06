export default async function createDracoModule() {
    const [{ default: createDecoder }, response] = await Promise.all([
        import('./draco_wasm_wrapper.mjs'),
        fetch(new URL('./draco_decoder.wasm', import.meta.url)),
    ]);
    if (!response.ok) throw new Error('DRACOLoader: Could not load the WebAssembly decoder.');
    return createDecoder({ wasmBinary: await response.arrayBuffer() });
}
