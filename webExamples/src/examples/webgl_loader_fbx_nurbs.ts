import {BufferGeometry, Color, Line, LineBasicMaterial} from 'threekt';
import {NURBSCurve} from 'threekt/geometry';
import {GridHelper} from 'threekt/helpers';
import {Vector4} from 'threekt/math';
import asset from './assets/fbx/nurbs.fbx?url';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(asset);
    if (!response.ok) throw new Error('Unable to load the NURBS FBX');
    const source = await response.text();
    const view = orbitExample(canvas, [2, 18, 30], [0, 12, 0], 45, 1, 2000);
    view.scene.add(new GridHelper(28, 28, Color.fromHex(0x303030), Color.fromHex(0x303030)));
    const material = new LineBasicMaterial(Color.fromHex(0x6677ff));
    const connections = new Map([...source.matchAll(/C: "OO",(\d+),(\d+)/g)].map(match => [match[1], match[2]]));
    const models = new Map([...source.matchAll(/Model: (\d+), "[^"]*", "NurbsCurve" \{([\s\S]*?)\n\t\}/g)]
        .map(match => [match[1], match[2]]));
    for (const match of source.matchAll(/Geometry: (\d+), "[^"]*", "NurbsCurve" \{([\s\S]*?)\n\t\}/g)) {
        const block = match[2];
        const degree = Number(block.match(/Order:\s*(\d+)/)![1]) - 1;
        const form = block.match(/Form:\s*"([^"]+)"/)![1];
        const values = (field: string) => block.match(new RegExp(field + ': \\*\\d+ \\{\\s*a:([^}]+)'))![1].trim().split(',').map(Number);
        const coordinates = values('Points');
        const knots = Float64Array.from(values('KnotVector'));
        const points: Vector4[] = [];
        for (let i = 0; i < coordinates.length; i += 4) points.push(new Vector4(...coordinates.slice(i, i + 4)));
        if (form === 'Closed') points.push(points[0]);
        if (form === 'Periodic') points.push(...points.slice(0, degree));
        const start = form === 'Periodic' ? degree : 0;
        const end = knots.length - 1 - start;
        const curve = new NURBSCurve(degree, knots, points, start, end);
        const line = new Line(new BufferGeometry().setFromPoints(curve.getPoints(points.length * 12)), material);
        const model = models.get(connections.get(match[1]) ?? '') ?? '';
        const translation = model.match(/P: "Lcl Translation"[^\n]*"A",([^\n]+)/);
        const scale = model.match(/P: "Lcl Scaling"[^\n]*"A",([^\n]+)/);
        if (translation) {
            const [x, y, z] = translation[1].split(',').map(Number);
            line.position.set(x, y, z);
        }
        if (scale) {
            const [x, y, z] = scale[1].split(',').map(Number);
            line.scale.set(x, y, z);
        }
        view.scene.add(line);
    }
    return view.frame();
}
