import {Color, ImageTexture, Mesh, MeshBasicMaterial} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import uncompressed from './assets/tiff/crate_uncompressed.tif?url';
import lzw from './assets/tiff/crate_lzw.tif?url';
import jpeg from './assets/tiff/crate_jpeg.tif?url';
import {orbitExample} from './orbitExample';

function decodeLzw(bytes: Uint8Array, size: number) {
    const dictionary = new Array<Uint8Array>(4096);
    for (let i = 0; i < 256; i++) dictionary[i] = Uint8Array.of(i);
    const output = new Uint8Array(size);
    let next = 258, width = 9, bit = 0, offset = 0;
    let previous: Uint8Array | undefined;
    while (bit + width <= bytes.length * 8 && offset < size) {
        let code = 0;
        for (let i = 0; i < width; i++, bit++) code = (code << 1) | ((bytes[bit >> 3] >> (7 - (bit & 7))) & 1);
        if (code === 256) {
            next = 258;
            width = 9;
            previous = undefined;
            continue;
        }
        if (code === 257) break;
        const entry = code < next ? dictionary[code] : code === next && previous ? append(previous, previous[0]) : undefined;
        if (!entry || offset + entry.length > size) throw new Error('Invalid TIFF LZW strip');
        output.set(entry, offset);
        offset += entry.length;
        if (previous && next < 4096) {
            dictionary[next++] = append(previous, entry[0]);
            if (next === (1 << width) - 1 && width < 12) width++;
        }
        previous = entry;
    }
    if (offset !== size) throw new Error('Incomplete TIFF LZW strip');
    return output;
}

function append(source: Uint8Array, value: number) {
    const result = new Uint8Array(source.length + 1);
    result.set(source);
    result[source.length] = value;
    return result;
}

async function readTiff(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error('Unable to fetch TIFF');
    const buffer = await response.arrayBuffer();
    const view = new DataView(buffer);
    const little = view.getUint16(0) === 0x4949;
    const short = (offset: number) => view.getUint16(offset, little);
    const long = (offset: number) => view.getUint32(offset, little);
    if (short(2) !== 42) throw new Error('Invalid TIFF signature');
    const directory = long(4);
    const tags = new Map<number, number[]>();
    const types: Record<number, number> = { 1: 1, 3: 2, 4: 4, 7: 1 };
    for (let i = 0; i < short(directory); i++) {
        const offset = directory + 2 + i * 12;
        const type = short(offset + 2), count = long(offset + 4), size = types[type];
        if (!size) continue;
        const start = size * count <= 4 ? offset + 8 : long(offset + 8);
        const read = size === 4 ? long : size === 2 ? short : (index: number) => view.getUint8(index);
        tags.set(short(offset), Array.from({ length: count }, (_, index) => read(start + size * index)));
    }
    const value = (tag: number, fallback = 0) => tags.get(tag)?.[0] ?? fallback;
    const width = value(256), height = value(257), compression = value(259), channels = value(277, 1);
    const offsets = tags.get(273)!, lengths = tags.get(279)!, rows = value(278, height);
    const drawing = document.createElement('canvas');
    drawing.width = width;
    drawing.height = height;
    const context = drawing.getContext('2d')!;
    if (compression === 7) {
        const tables = Uint8Array.from(tags.get(347) ?? []);
        for (const [i, offset] of offsets.entries()) {
            const strip = new Uint8Array(buffer, offset, lengths[i]);
            const parts = tables.length ? [tables.slice(0, -2), strip.slice(2)] : [strip];
            const image = await createImageBitmap(new Blob(parts, { type: 'image/jpeg' }));
            context.drawImage(image, 0, i * rows);
            image.close();
        }
    } else {
        const image = context.createImageData(width, height);
        const palette = tags.get(320);
        for (const [i, offset] of offsets.entries()) {
            const size = width * Math.min(rows, height - i * rows) * channels;
            const source = new Uint8Array(buffer, offset, lengths[i]);
            if (compression !== 1 && compression !== 5) throw new Error('Unsupported TIFF compression');
            const strip = compression === 5 ? decodeLzw(source, size) : source;
            if (value(317) === 2) {
                for (let j = 0; j < strip.length; j++) {
                    if (j % (width * channels) >= channels) strip[j] += strip[j - channels];
                }
            }
            for (let j = 0; j < size / channels; j++) {
                const pixel = (i * rows * width + j) * 4;
                for (let c = 0; c < 3; c++) image.data[pixel + c] = palette
                    ? palette[c * (palette.length / 3) + strip[j]] >> 8 : strip[j * channels + c];
                image.data[pixel + 3] = 255;
            }
        }
        context.putImageData(image, 0, 0);
    }
    return new ImageTexture(drawing);
}

export async function createExample(canvas: HTMLCanvasElement) {
    const textures = await Promise.all([uncompressed, lzw, jpeg].map(readTiff));
    const view = orbitExample(canvas, [0, 0, 4.8], [0, 0, 0], 45, 0.01, 10);
    const plane = new PlaneGeometry();
    textures.forEach((texture, i) => {
        const mesh = new Mesh(plane, new MeshBasicMaterial(Color.fromHex(0xffffff), texture));
        mesh.position.x = 1.5 * (i - 1);
        view.scene.add(mesh);
    });
    return view.frame(undefined, () => textures.forEach(texture => texture.dispose()));
}
