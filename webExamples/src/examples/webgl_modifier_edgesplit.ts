import {
  BufferGeometry,
  Color,
  Float32BufferAttribute,
  HemisphereLight,
  Mesh,
  MeshStandardMaterial,
  Uint32BufferAttribute
} from 'threekt';
import {OBJLoader} from 'threekt/loaders-wavefront';
import {Vector3} from 'threekt/math';
import obj from './assets/cerberus/Cerberus.obj?url';
import texture from './assets/cerberus/Cerberus_A.jpg?url';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

type Vertex = { point: Vector3; normal: Vector3; uv: [number, number] };

function weld(source: BufferGeometry) {
    const geometry = source.getIndex() ? source.toNonIndexed() : source;
    const position = geometry.getAttribute('position')!;
    const normal = geometry.getAttribute('normal')!;
    const uv = geometry.getAttribute('uv')!;
    const vertices: Vertex[] = [];
    const indices = new Int32Array(position.count);
    const byKey = new Map<string, number>();
    for (let i = 0; i < position.count; i++) {
        const point = new Vector3(position.getX(i), position.getY(i), position.getZ(i));
        const direction = new Vector3(normal.getX(i), normal.getY(i), normal.getZ(i));
        const texcoord: [number, number] = [uv.getX(i), uv.getY(i)];
        const key = [point.x, point.y, point.z, direction.x, direction.y, direction.z, ...texcoord]
            .map(value => Math.round(value * 10000)).join('/');
        let index = byKey.get(key);
        if (index === undefined) {
            index = vertices.length;
            vertices.push({ point, normal: direction, uv: texcoord });
            byKey.set(key, index);
        }
        indices[i] = index;
    }
    const corners = vertices.map(() => [] as number[]);
    indices.forEach((index, corner) => corners[index].push(corner));
    const a = new Vector3(), b = new Vector3();
    const faces = Array.from({ length: indices.length / 3 }, (_, i) => {
        const [p, q, r] = [0, 1, 2].map(j => vertices[indices[i * 3 + j]].point);
        return new Vector3().crossVectors(a.subVectors(q, p), b.subVectors(r, p)).normalize();
    });
    return { vertices, indices, corners, faces };
}

function buildGeometry(base: ReturnType<typeof weld>, cutoff: number | null, keepNormals: boolean) {
    const vertices = base.vertices.slice();
    const indices = base.indices.slice();
    const splitVertices = new Set<number>();
    if (cutoff !== null) {
        const limit = Math.cos(cutoff) - 0.001;
        const faceNormal = (corner: number) => base.faces[Math.floor(corner / 3)];
        base.corners.forEach((corners, index) => {
            let remaining = corners;
            let first = true;
            while (remaining.length > 0) {
                let largest: number[] = [];
                for (const reference of remaining) {
                    const normal = faceNormal(reference);
                    const group = remaining.filter(corner => corner === reference || faceNormal(corner).dot(normal) >= limit);
                    if (group.length > largest.length) largest = group;
                    if (largest.length === remaining.length) break;
                }
                if (!first) {
                    const duplicate = vertices.push(vertices[index]) - 1;
                    largest.forEach(corner => { indices[corner] = duplicate; });
                    splitVertices.add(index);
                    splitVertices.add(duplicate);
                }
                first = false;
                const resolved = new Set(largest);
                remaining = remaining.filter(corner => !resolved.has(corner));
            }
        });
    }
    const geometry = new BufferGeometry()
        .setIndex(new Uint32BufferAttribute(indices, 1))
        .setAttribute('position', new Float32BufferAttribute(new Float32Array(vertices.flatMap(({ point }) => [point.x, point.y, point.z])), 3))
        .setAttribute('uv', new Float32BufferAttribute(new Float32Array(vertices.flatMap(vertex => vertex.uv)), 2));
    geometry.computeVertexNormals();
    if (keepNormals || cutoff === null) {
        const normal = geometry.getAttribute('normal') as Float32BufferAttribute;
        vertices.forEach((vertex, index) => {
            if (!splitVertices.has(index)) normal.setXYZ(index, vertex.normal.x, vertex.normal.y, vertex.normal.z);
        });
    }
    return geometry;
}

export async function createExample(canvas: HTMLCanvasElement) {
    const [response, map] = await Promise.all([fetch(obj), loadImageTexture(texture)]);
    if (!response.ok) throw new Error(`Could not load Cerberus (HTTP ${response.status}).`);
    const meshSource = new OBJLoader().parse(await response.text()).children.asJsReadonlyArrayView().find(child => child instanceof Mesh) as Mesh;
    const base = weld(meshSource.geometry);
    const view = orbitExample(canvas, [0, 0, 4], [0, 0, 0], 75);
    view.controls.enableDamping = true;
    view.controls.dampingFactor = 0.25;
    view.controls.rotateSpeed = 0.35;
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x444444), 3));

    const material = new MeshStandardMaterial();
    let angle = 20;
    let enabled = true;
    let keepNormals = true;
    const mesh = new Mesh(buildGeometry(base, angle * Math.PI / 180, keepNormals), material);
    mesh.rotation.y = -Math.PI / 2;
    mesh.scale.setScalar(3.5);
    mesh.translateZ(1.5);
    view.scene.add(mesh);

    function rebuild() {
        const previous = mesh.geometry;
        mesh.geometry = buildGeometry(base, enabled ? angle * Math.PI / 180 : null, keepNormals);
        previous.dispose();
    }
    const panel = examplePanel(canvas);
    addToggle(panel, 'Show map', false, value => { material.map = value ? map : null; });
    addToggle(panel, 'Smooth shading', true, value => { material.flatShading = !value; });
    addToggle(panel, 'Edge split', enabled, value => { enabled = value; rebuild(); });
    addRange(panel, 'Cutoff angle', 0, 180, angle, value => { angle = value; rebuild(); }, 1);
    addToggle(panel, 'Keep normals on unsplit vertices', keepNormals, value => { keepNormals = value; rebuild(); });
    return view.frame(undefined, () => panel.remove());
}
