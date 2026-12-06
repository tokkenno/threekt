import {BufferGeometry, Color, Float32BufferAttribute, Mesh, Uniform, Uniforms} from 'threekt';
import {FontLoader, TextGeometry} from 'threekt/loaders-fonts';
import {Vector3} from 'threekt/math';
import {ShaderMaterial} from 'threekt/render-gl';
import fontUrl from './assets/fonts/helvetiker_bold.typeface.json?url';
import {orbitExample} from './orbitExample';

type Vertex = { position: Vector3; normal: Vector3 };
type Triangle = [Vertex, Vertex, Vertex];

function tessellate(geometry: BufferGeometry, length: number, iterations: number) {
    const positions = geometry.getAttribute('position')!;
    const normals = geometry.getAttribute('normal')!;
    const read = (index: number): Vertex => ({
        position: new Vector3(positions.getX(index), positions.getY(index), positions.getZ(index)),
        normal: new Vector3(normals.getX(index), normals.getY(index), normals.getZ(index)),
    });
    let triangles: Triangle[] = [];
    for (let index = 0; index < positions.count; index += 3) triangles.push([read(index), read(index + 1), read(index + 2)]);
    const maxLengthSq = length * length;
    for (let pass = 0; pass < iterations; pass++) {
        const next: Triangle[] = [];
        for (const face of triangles) {
            let longestEdge = -1;
            let longest = maxLengthSq;
            for (let i = 0; i < 3; i++) {
                const distance = face[i].position.distanceToSquared(face[(i + 1) % 3].position);
                if (distance > longest) { longest = distance; longestEdge = i; }
            }
            if (longestEdge < 0) {
                next.push(face);
                continue;
            }
            const a = face[longestEdge], b = face[(longestEdge + 1) % 3], c = face[(longestEdge + 2) % 3];
            const midpoint = {
                position: a.position.copy().lerp(b.position, 0.5),
                normal: a.normal.copy().lerp(b.normal, 0.5),
            };
            next.push([a, midpoint, c], [midpoint, b, c]);
        }
        if (next.length === triangles.length) break;
        triangles = next;
    }
    return triangles;
}

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(fontUrl);
    if (!response.ok) throw new Error(`Could not load the font (HTTP ${response.status}).`);
    const font = new FontLoader().parse(await response.text());
    const text = new TextGeometry('THREE.JS', Object.assign(new TextGeometry.Parameters(), {
        font, size: 40, depth: 5, curveSegments: 3, bevelThickness: 2, bevelSize: 1, bevelEnabled: true,
    }));
    text.center();
    const triangles = tessellate(text.getIndex() ? text.toNonIndexed() : text, 8, 6);
    const position = new Float32Array(triangles.length * 9);
    const normal = new Float32Array(position.length);
    const colors = new Float32Array(position.length);
    const displacement = new Float32Array(position.length);
    const color = new Color(0, 0, 0);
    triangles.forEach((face, index) => {
        color.setHSL(0.2 * Math.random(), 0.5 + 0.5 * Math.random(), 0.5 + 0.5 * Math.random());
        const distance = 10 * (0.5 - Math.random());
        face.forEach((vertex, corner) => {
            const offset = index * 9 + corner * 3;
            position.set([vertex.position.x, vertex.position.y, vertex.position.z], offset);
            normal.set([vertex.normal.x, vertex.normal.y, vertex.normal.z], offset);
            colors.set([color.r, color.g, color.b], offset);
            displacement.fill(distance, offset, offset + 3);
        });
    });

    const amplitude = new Uniform(0);
    const material = new ShaderMaterial(`
        uniform float amplitude;
        attribute vec3 customColor;
        attribute vec3 displacement;
        varying vec3 vNormal, vColor;
        void main() {
            vNormal = normal;
            vColor = customColor;
            vec3 displaced = position + normal * amplitude * displacement;
            gl_Position = projectionMatrix * modelViewMatrix * vec4(displaced, 1.0);
        }
    `, `
        varying vec3 vNormal, vColor;
        void main() {
            float directional = max(dot(vNormal, normalize(vec3(1.0))), 0.0);
            gl_FragColor = vec4((0.4 + directional) * vColor, 1.0);
        }
    `, new Uniforms().set('amplitude', amplitude));
    const geometry = new BufferGeometry()
        .setAttribute('position', new Float32BufferAttribute(position, 3))
        .setAttribute('normal', new Float32BufferAttribute(normal, 3))
        .setAttribute('customColor', new Float32BufferAttribute(colors, 3))
        .setAttribute('displacement', new Float32BufferAttribute(displacement, 3));
    const view = orbitExample(canvas, [-100, 100, 200], [0, 0, 0], 40, 1, 10000);
    view.scene.background = Color.fromHex(0x050505);
    view.scene.add(new Mesh(geometry, material));
    return view.frame(seconds => { amplitude.value = 1 + Math.sin(seconds * 0.5); });
}
