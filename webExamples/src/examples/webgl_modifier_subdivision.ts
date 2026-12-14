import {
  BufferGeometry,
  Color,
  ColorSpace,
  DirectionalLight,
  HemisphereLight,
  Mesh,
  MeshBasicMaterial,
  MeshStandardMaterial,
  Wrapping
} from 'threekt';
import {
  BoxGeometry,
  CapsuleGeometry,
  CircleGeometry,
  ConeGeometry,
  CylinderGeometry,
  DodecahedronGeometry,
  IcosahedronGeometry,
  LatheGeometry,
  OctahedronGeometry,
  PlaneGeometry,
  RingGeometry,
  SphereGeometry,
  TetrahedronGeometry,
  TorusGeometry,
  TorusKnotGeometry,
} from 'threekt/geometry';
import {Vector2} from 'threekt/math';
import {LoopSubdivision} from 'threekt/modifiers';
import gridUrl from './assets/uv_grid_opengl.jpg';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const grid = await loadImageTexture(gridUrl);
    grid.colorSpace = ColorSpace.SRGB;
    grid.wrapS = grid.wrapT = Wrapping.Repeat;
    const view = orbitExample(canvas, [0, 0.7, 2.1], [0, 0, 0], 75);
    view.controls.rotateSpeed = 0.5;
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x737373), 3));
    for (const z of [-1, 1]) {
        const light = new DirectionalLight(Color.fromHex(0xffffff), 1.5);
        light.position.set(0, 1, z);
        view.scene.add(light);
    }
    const material = new MeshStandardMaterial();
    material.map = grid;
    const wireMaterial = new MeshBasicMaterial();
    wireMaterial.wireframe = true;
    wireMaterial.polygonOffset = true;
    wireMaterial.polygonOffsetFactor = -1;
    wireMaterial.polygonOffsetUnits = -1;
    const meshes = [-0.7, 0.7].map(x => {
        const shape = new Mesh(new BufferGeometry(), material);
        const wire = new Mesh(shape.geometry, wireMaterial);
        shape.position.x = wire.position.x = x;
        wire.visible = false;
        view.scene.add(shape);
        view.scene.add(wire);
        return {shape, wire};
    });
    const primitives = {
        Box: () => new BoxGeometry(),
        Capsule: () => new CapsuleGeometry(0.5, 0.5, 3, 5),
        Circle: () => new CircleGeometry(0.6, 10),
        Cone: () => new ConeGeometry(0.6, 1.5, 5, 3),
        Cylinder: () => new CylinderGeometry(0.5, 0.5, 1, 5, 4),
        Dodecahedron: () => new DodecahedronGeometry(0.6),
        Icosahedron: () => new IcosahedronGeometry(0.6),
        Lathe: () => new LatheGeometry(Array.from({length: 13}, (_, index) => {
            const i = index * 5;
            return new Vector2((Math.sin(i * 0.2) * Math.sin(i * 0.1) * 15 + 50) * 0.009, (i - 5) * 0.015);
        }), 4).center(),
        Octahedron: () => new OctahedronGeometry(0.7),
        Plane: () => new PlaneGeometry(),
        Ring: () => new RingGeometry(0.3, 0.6, 10),
        Sphere: () => new SphereGeometry(0.6, 8, 4),
        Tetrahedron: () => new TetrahedronGeometry(0.8),
        Torus: () => new TorusGeometry(0.48, 0.24, 4, 6),
        'Torus knot': () => new TorusKnotGeometry(0.38, 0.18, 20, 4),
    };
    const modifier = new LoopSubdivision();
    let primitive: keyof typeof primitives = 'Box';
    let iterations = 3, uvSmooth = false, preserveEdges = false, flatOnly = false, limit = 25_000;
    const panel = examplePanel(canvas);
    function rebuild() {
        const original = primitives[primitive]();
        const modified = modifier.modify(original, iterations, uvSmooth, preserveEdges, flatOnly, limit);
        for (const [index, geometry] of [original, modified].entries()) {
            const {shape, wire} = meshes[index];
            shape.geometry.dispose();
            shape.geometry = wire.geometry = geometry;
        }
    }
    addSelect(panel, 'Geometry', Object.fromEntries(Object.keys(primitives).map(name => [name, name])), primitive,
        value => { primitive = value as keyof typeof primitives; rebuild(); });
    addRange(panel, 'Iterations', 0, 5, iterations, value => { iterations = value; rebuild(); }, 1);
    addToggle(panel, 'Smooth UVs', uvSmooth, value => { uvSmooth = value; rebuild(); });
    addToggle(panel, 'Preserve boundaries', preserveEdges, value => { preserveEdges = value; rebuild(); });
    addToggle(panel, 'Split triangles only', flatOnly, value => { flatOnly = value; rebuild(); });
    addRange(panel, 'Triangle limit', 1000, 50_000, limit, value => { limit = value; rebuild(); }, 1000);
    addToggle(panel, 'Flat shading', false, value => { material.flatShading = value; });
    addToggle(panel, 'Texture', true, value => { material.map = value ? grid : null; });
    addToggle(panel, 'Wireframe', false, value => { meshes.forEach(({wire}) => { wire.visible = value; }); });
    rebuild();

    return view.frame(undefined, () => {
        panel.remove();
        material.dispose();
        wireMaterial.dispose();
        grid.dispose();
        meshes.forEach(({shape}) => shape.geometry.dispose());
    });
}
