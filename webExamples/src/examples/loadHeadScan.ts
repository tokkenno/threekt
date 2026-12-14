import head from './assets/gallery-20/head256x256x109.zip?url';

export async function loadHeadScan() {
    const response = await fetch(head);
    if (!response.ok) throw new Error('Could not load the head scan.');
    const zip = new DataView(await response.arrayBuffer());
    const start = 30 + zip.getUint16(26, true) + zip.getUint16(28, true);
    const compressed = new Uint8Array(zip.buffer, start, zip.getUint32(18, true));
    const stream = new Blob([compressed]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
    const bytes = await new Response(stream).arrayBuffer();
    if (bytes.byteLength !== 256 * 256 * 109) throw new Error('Invalid head scan dimensions.');
    return bytes;
}
