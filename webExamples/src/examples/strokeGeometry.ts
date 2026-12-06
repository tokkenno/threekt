import {BufferGeometry, Float32BufferAttribute} from 'threekt';

type Point = { x: number; y: number };

export function strokeGeometry(points: readonly Point[], width: number, closed: boolean) {
    const path = points.filter((point, i) => i === 0 || point.x !== points[i - 1].x || point.y !== points[i - 1].y);
    if (closed && path.length > 1 && path[0].x === path.at(-1)!.x && path[0].y === path.at(-1)!.y) path.pop();
    const normal = (a: Point, b: Point) => {
        const x = b.x - a.x, y = b.y - a.y;
        const length = Math.hypot(x, y);
        return length ? { x: -y / length, y: x / length } : { x: 0, y: 0 };
    };
    const edges = path.map((point, i) => {
        const previous = normal(path[(i + path.length - 1) % path.length], point);
        const next = normal(point, path[(i + 1) % path.length]);
        const before = !closed && i === 0 ? next : previous;
        const after = !closed && i === path.length - 1 ? previous : next;
        const scale = width / (2 * Math.max(0.25, 1 + before.x * after.x + before.y * after.y));
        const dx = (before.x + after.x) * scale, dy = (before.y + after.y) * scale;
        return [[point.x + dx, point.y + dy, 0], [point.x - dx, point.y - dy, 0]];
    });
    const vertices: number[] = [];
    for (let i = 0; i < edges.length - (closed ? 0 : 1); i++) {
        const [a, b] = edges[i];
        const [c, d] = edges[(i + 1) % edges.length];
        vertices.push(...a, ...b, ...c, ...c, ...b, ...d);
    }
    return new BufferGeometry().setAttribute('position', new Float32BufferAttribute(new Float32Array(vertices), 3));
}
