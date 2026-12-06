import {FontLoader} from 'threekt/loaders-fonts';

/** Reads the BMP character map and simple quadratic glyphs used by KenPixel. */
export function readExampleTrueType(buffer: ArrayBuffer) {
    const view = new DataView(buffer);
    const u16 = (offset: number) => view.getUint16(offset);
    const i16 = (offset: number) => view.getInt16(offset);
    const u32 = (offset: number) => view.getUint32(offset);
    const tables = new Map<string, number>();
    for (let i = 0; i < u16(4); i++) {
        const offset = 12 + i * 16;
        const name = new TextDecoder().decode(new Uint8Array(buffer, offset, 4));
        tables.set(name, u32(offset + 8));
    }
    const table = (name: string) => {
        const offset = tables.get(name);
        if (offset === undefined) throw new Error('Missing TrueType table ' + name);
        return offset;
    };
    const cmap = table('cmap'), glyf = table('glyf'), head = table('head'), loca = table('loca');
    const hhea = table('hhea'), hmtx = table('hmtx'), post = table('post');
    const longLocations = i16(head + 50) === 1;
    const location = (glyph: number) => longLocations ? u32(loca + glyph * 4) : u16(loca + glyph * 2) * 2;
    let format4: number | undefined;
    for (let i = 0; i < u16(cmap + 2); i++) {
        const offset = cmap + u32(cmap + 8 + i * 8);
        if (u16(offset) === 4) { format4 = offset; break; }
    }
    if (format4 === undefined) throw new Error('No BMP TrueType character map');
    const segments = u16(format4 + 6) / 2;
    const ends = format4 + 14, starts = ends + segments * 2 + 2;
    const deltas = starts + segments * 2, ranges = deltas + segments * 2;

    function outline(glyph: number) {
        const offset = glyf + location(glyph);
        if (location(glyph) === location(glyph + 1)) return '';
        const contours = i16(offset);
        if (contours <= 0) throw new Error('Expected a simple TrueType outline');
        const endPoints = Array.from({ length: contours }, (_, i) => u16(offset + 10 + i * 2));
        const count = endPoints.at(-1)! + 1;
        let cursor = offset + 10 + contours * 2;
        cursor += u16(cursor) + 2;
        const flags: number[] = [];
        while (flags.length < count) {
            const flag = view.getUint8(cursor++);
            const repetitions = flag & 8 ? view.getUint8(cursor++) : 0;
            for (let i = 0; i <= repetitions; i++) flags.push(flag);
        }
        const readAxis = (shortMask: number, signMask: number) => {
            let sum = 0;
            return flags.map(flag => {
                if (flag & shortMask) sum += view.getUint8(cursor++) * (flag & signMask ? 1 : -1);
                else if (!(flag & signMask)) { sum += i16(cursor); cursor += 2; }
                return sum;
            });
        };
        const x = readAxis(2, 16), y = readAxis(4, 32);
        const commands: string[] = [];
        let first = 0;
        for (const end of endPoints) {
            const path = flags.slice(first, end + 1).map((flag, i) => ({ x: x[first + i], y: y[first + i], on: Boolean(flag & 1) }));
            const midpoint = (a: typeof path[number], b: typeof path[number]) => ({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, on: true });
            const expanded = path.flatMap((point, i) => {
                const next = path[(i + 1) % path.length];
                return point.on || next.on ? [point] : [point, midpoint(point, next)];
            });
            const start = expanded.findIndex(point => point.on);
            const ordered = [...expanded.slice(start), ...expanded.slice(0, start), expanded[start]];
            commands.push('m', String(ordered[0].x), String(ordered[0].y));
            for (let i = 1; i < ordered.length; i++) {
                const point = ordered[i];
                if (point.on) commands.push('l', String(point.x), String(point.y));
                else {
                    const target = ordered[++i];
                    commands.push('q', String(target.x), String(target.y), String(point.x), String(point.y));
                }
            }
            first = end + 1;
        }
        return commands.join(' ');
    }
    const glyphs: Record<string, { ha: number; o: string }> = {};
    for (let segment = 0; segment < segments; segment++) {
        const end = Math.min(0xfffe, u16(ends + 2 * segment));
        const start = u16(starts + 2 * segment);
        const delta = i16(deltas + 2 * segment);
        const range = ranges + 2 * segment;
        for (let code = start; code <= end; code++) {
            const index = u16(range) ? u16(range + u16(range) + (code - start) * 2) : code;
            const glyph = index ? (index + delta) & 0xffff : 0;
            if (glyph) glyphs[String.fromCharCode(code)] = {
                ha: u16(hmtx + 4 * Math.min(glyph, u16(hhea + 34) - 1)), o: outline(glyph),
            };
        }
    }
    return new FontLoader().parse(JSON.stringify({
        familyName: 'KenPixel', resolution: u16(head + 18), ascender: i16(hhea + 4),
        underlineThickness: i16(post + 10), boundingBox: { yMin: i16(head + 38), yMax: i16(head + 42) }, glyphs,
    }));
}
