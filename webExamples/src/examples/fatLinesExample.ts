import {
  BufferGeometry,
  Color,
  CoreVector3,
  Float32BufferAttribute,
  Mesh,
  MeshBasicMaterial,
  Side,
  Uniform,
  Uniforms
} from 'threekt';
import {CatmullRomCurve3, IcosahedronGeometry, SphereGeometry, WireframeGeometry} from 'threekt/geometry';
import {Vector2, Vector3} from 'threekt/math';
import {ShaderMaterial} from 'threekt/render-gl';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {hilbert3D} from './hilbert3D';
import {orbitExample} from './orbitExample';

type Segment = {start: Vector3; end: Vector3; from: Color; to: Color};

export function fatLinesExample(canvas: HTMLCanvasElement, mode: 'curve' | 'wireframe' | 'raycast') {
    const view = orbitExample(canvas, [-40, 0, 60], [0, 0, 0], 40, 1, 1000);
    view.scene.background = Color.fromHex(0x171717);
    const segments: Segment[] = [];
    if (mode === 'wireframe') {
        const edges = new WireframeGeometry(new IcosahedronGeometry(20, 1)).getAttribute('position')!;
        const blue = Color.fromHex(0x4080ff);
        for (let i = 0; i < edges.count; i += 2) {
            const point = (index: number) => new Vector3(edges.getX(index), edges.getY(index), edges.getZ(index));
            segments.push({start: point(i), end: point(i + 1), from: blue, to: blue});
        }
    } else {
        const points = mode === 'raycast' ? Array.from({length: 100}, (_, i) => {
            const t = (i - 50) * 0.4;
            return new Vector3(t * Math.sin(2 * t), t, t * Math.cos(2 * t));
        }) : hilbert3D(new Vector3(), 20, 1);
        const spline = new CatmullRomCurve3(points);
        const samples = 1000;
        const shade = (i: number) => new Color(1, 1, 1).setHSL(i / samples, 1, 0.5);
        let start = spline.getPoint(0), from = shade(0);
        for (let i = 1; i <= samples; i++) {
            const end = spline.getPoint(i / samples), to = shade(i);
            segments.push({start, end, from, to});
            start = end;
            from = to;
        }
    }
    const startValues: number[] = [], endValues: number[] = [], styles: number[] = [], colors: number[] = [], corners: number[] = [];
    let distance = 0;
    for (const {start, end, from, to} of segments) {
        const length = start.distanceTo(end);
        for (const [along, side] of [[0, -1], [1, -1], [1, 1], [0, -1], [1, 1], [0, 1]]) {
            startValues.push(start.x, start.y, start.z);
            endValues.push(end.x, end.y, end.z);
            corners.push(along, side);
            styles.push(distance + length * along);
            const color = along ? to : from;
            colors.push(color.r, color.g, color.b);
        }
        distance = mode === 'wireframe' ? 0 : distance + length;
    }
    const geometry = new BufferGeometry()
        .setAttribute('position', new Float32BufferAttribute(new Float32Array(startValues), 3))
        .setAttribute('endPoint', new Float32BufferAttribute(new Float32Array(endValues), 3))
        .setAttribute('corner', new Float32BufferAttribute(new Float32Array(corners), 2))
        .setAttribute('distanceAlong', new Float32BufferAttribute(new Float32Array(styles), 1))
        .setAttribute('lineColor', new Float32BufferAttribute(new Float32Array(colors), 3));
    const resolution = new Vector2();
    const width = new Uniform(5), world = new Uniform(0), dashed = new Uniform(0), pattern = new Uniform(2);
    const material = new ShaderMaterial(`
        attribute vec3 endPoint, lineColor;
        attribute vec2 corner;
        attribute float distanceAlong;
        uniform vec2 resolution;
        uniform float width, world;
        varying vec3 tint;
        varying float distanceOnLine;
        void main() {
            vec4 a = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
            vec4 b = projectionMatrix * modelViewMatrix * vec4(endPoint, 1.0);
            vec2 pc = (b.xy / b.w - a.xy / a.w) * resolution;
            vec2 dir = pc / max(1e-5, length(pc));
            gl_Position = mix(a,b,corner.x);
            float pixels = mix(width, width * projectionMatrix[1][1] * resolution.y * 0.5 / gl_Position.w, world);
            vec2 offset = vec2(-dir.y,dir.x) * corner.y + dir * (corner.x * 2.0 - 1.0);
            gl_Position.xy += offset * pixels / resolution * gl_Position.w;
            tint = lineColor;
            distanceOnLine = distanceAlong;
        }
    `, `
        uniform float dashed, pattern;
        varying vec3 tint;
        varying float distanceOnLine;
        void main() {
            if (dashed > 0.5 && mod(distanceOnLine, pattern) > pattern * 0.5) discard;
            gl_FragColor = vec4(pow(tint, vec3(1.0/2.2)), 1.0);
        }
    `, new Uniforms().set('resolution', new Uniform(resolution)).set('width', width).set('world', world)
        .set('dashed', dashed).set('pattern', pattern));
    material.side = Side.Double;
    const line = new Mesh(geometry, material);
    line.frustumCulled = false;
    view.scene.add(line);
    const panel = examplePanel(canvas);
    addRange(panel, 'Line width', 1, 12, 5, value => { width.value = value; }, 0.25);
    addToggle(panel, 'World units', false, value => { world.value = Number(value); });
    addToggle(panel, 'Dashed', false, value => { dashed.value = Number(value); });
    addRange(panel, 'Dash period', 0.25, 12, 2, value => { pattern.value = value; }, 0.25);
    const marker = new Mesh(new SphereGeometry(0.35, 12, 8), new MeshBasicMaterial(Color.fromHex(0x00ff00)));
    marker.material.depthTest = false;
    marker.renderOrder = 1;
    marker.visible = false;
    if (mode === 'raycast') view.scene.add(marker);
    let cursor: Vector2 | undefined;
    function move(event: PointerEvent) {
        const rect = canvas.getBoundingClientRect();
        cursor = new Vector2(event.clientX - rect.left, rect.bottom - event.clientY);
    }
    function leave() { cursor = undefined; }
    if (mode === 'raycast') {
        canvas.addEventListener('pointermove', move);
        canvas.addEventListener('pointerleave', leave);
    }
    const a = new Vector3(), b = new Vector3();
    return view.frame(() => {
        resolution.set(canvas.clientWidth, canvas.clientHeight);
        marker.visible = false;
        if (!cursor) return;
        view.camera.updateMatrixWorld();
        let best = Infinity;
        for (const {start, end} of segments) {
            CoreVector3.project(a.set(start.x, start.y, start.z), view.camera);
            CoreVector3.project(b.set(end.x, end.y, end.z), view.camera);
            const x = (a.x + 1) * resolution.x / 2, y = (a.y + 1) * resolution.y / 2;
            const dx = (b.x - a.x) * resolution.x / 2, dy = (b.y - a.y) * resolution.y / 2;
            const t = Math.max(0, Math.min(1, ((cursor.x - x) * dx + (cursor.y - y) * dy) / (dx * dx + dy * dy)));
            const error = Math.hypot(cursor.x - x - t * dx, cursor.y - y - t * dy);
            const limit = Number(width.value) * (world.value ? resolution.y / (2 * view.camera.position.distanceTo(start)) : 0.5) + 2;
            if (error < limit && error < best) {
                best = error;
                marker.position.lerpVectors(start, end, t);
                marker.visible = true;
            }
        }
    }, () => {
        panel.remove();
        canvas.removeEventListener('pointermove', move);
        canvas.removeEventListener('pointerleave', leave);
    });
}
