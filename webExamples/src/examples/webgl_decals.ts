import {
    AmbientLight, BufferGeometry, Color, ColorSpace, DirectionalLight, Float32BufferAttribute, Line, LineBasicMaterial,
    Mesh, MeshNormalMaterial, MeshPhongMaterial, PerspectiveCamera, Raycaster, Scene, type Texture,
} from 'threekt';
import { DomInputSurface, OrbitControls } from 'threekt/controls';
import { BoxGeometry, DecalGeometry } from 'threekt/geometry';
import { Euler, Matrix3, Vector2, Vector3 } from 'threekt/math';
import { WebGL2Context, WebGLRenderer } from 'threekt/render-gl';
import headUrl from './assets/lee-perry-smith/LeePerrySmith.glb?url';
import normalUrl from './assets/lee-perry-smith/Infinite-Level_02_Tangent_SmoothUV.jpg?url';
import diffuseUrl from './assets/lee-perry-smith/Map-COL.jpg?url';
import specularUrl from './assets/lee-perry-smith/Map-SPEC.jpg?url';
import decalDiffuseUrl from './assets/decal/decal-diffuse.png?url';
import decalNormalUrl from './assets/decal/decal-normal.jpg?url';
import { addRange, addToggle, examplePanel } from './exampleControls';
import { loadExampleGlb } from './exampleGlb';
import { fitPerspective } from './fitPerspective';
import { loadImageTexture } from './loadImageTexture';
import { setPointer } from './raycastPointer';
import { readExampleGltfGeometry } from './readExampleGltf';

/**
 * Port of `webgl_decals`: clicking the Lee Perry-Smith head projects a randomly rotated and scaled decal with
 * `DecalGeometry`, and a line follows the surface normal under the pointer.
 *
 * Deviations: lil-gui is replaced by the example panel (min/max scale ranges, a rotate checkbox and a clear
 * button); Threekt materials have no `clone()`, so each decal gets a new material built like upstream's template;
 * a click is a pointerup within 5 px of its pointerdown instead of "OrbitControls did not emit change"; and the
 * stats panel is omitted.
 */
export async function createExample(canvas: HTMLCanvasElement) {
    const [glb, map, specularMap, normalMap, decalDiffuse, decalNormal] = await Promise.all([
        loadExampleGlb(headUrl),
        ...[diffuseUrl, specularUrl, normalUrl, decalDiffuseUrl, decalNormalUrl].map(loadImageTexture),
    ] as const);
    // Color maps are sRGB (the Texture default); data maps are not.
    for (const texture of [specularMap, normalMap, decalNormal] as Texture[]) texture.colorSpace = ColorSpace.None;

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const scene = new Scene();

    const camera = new PerspectiveCamera(45, 1, 1, 1000);
    camera.position.z = 120;

    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.minDistance = 50;
    controls.maxDistance = 200;

    scene.add(new AmbientLight(Color.fromHex(0x666666)));

    const dirLight1 = new DirectionalLight(Color.fromHex(0xffddcc), 3);
    dirLight1.position.set(1, 0.75, 0.5);
    scene.add(dirLight1);

    const dirLight2 = new DirectionalLight(Color.fromHex(0xccccff), 3);
    dirLight2.position.set(-1, 0.75, -0.5);
    scene.add(dirLight2);

    const lineGeometry = new BufferGeometry();
    lineGeometry.setAttribute('position', new Float32BufferAttribute(new Float32Array(6), 3));
    const line = new Line(lineGeometry, new LineBasicMaterial());
    scene.add(line);

    // The head: the glTF node has no transform, and upstream scales it by 10.
    const headMaterial = new MeshPhongMaterial(Color.fromHex(0xffffff));
    headMaterial.specular.setHex(0x111111);
    headMaterial.map = map;
    headMaterial.specularMap = specularMap;
    headMaterial.normalMap = normalMap;
    headMaterial.shininess = 25;
    const mesh = new Mesh(readExampleGltfGeometry(glb.json, glb.buffer, 0, glb.start), headMaterial);
    scene.add(mesh);
    mesh.scale.multiplyScalar(10);
    mesh.updateMatrixWorld();

    const raycaster = new Raycaster();

    const mouseHelper = new Mesh(new BoxGeometry(1, 1, 10), new MeshNormalMaterial());
    mouseHelper.visible = false;
    scene.add(mouseHelper);

    const intersection = { intersects: false, point: new Vector3(), normal: new Vector3() };
    const mouse = new Vector2();

    const params = { minScale: 10, maxScale: 20, rotate: true };
    const decals: Mesh[] = [];
    const position = new Vector3();
    const orientation = new Euler();
    const size = new Vector3(10, 10, 10);

    /** Builds the material of one decal, as upstream's `decalMaterial.clone()` with a random color. */
    function decalMaterial() {
        const material = new MeshPhongMaterial(Color.fromHex(Math.floor(Math.random() * 0xffffff)));
        material.specular.setHex(0x444444);
        material.map = decalDiffuse;
        material.normalMap = decalNormal;
        material.normalScale.set(1, 1);
        material.shininess = 30;
        material.transparent = true;
        material.depthTest = true;
        material.depthWrite = false;
        material.polygonOffset = true;
        material.polygonOffsetFactor = -4;
        material.wireframe = false;
        return material;
    }

    function checkIntersection(event: PointerEvent) {
        setPointer(canvas, event, mouse);
        raycaster.setFromCamera(mouse, camera);
        const intersects = raycaster.intersectObject(mesh, false);
        const hit = intersects[0];
        const face = hit?.face;
        if (!hit || !face) {
            intersection.intersects = false;
            return;
        }

        const p = hit.point;
        mouseHelper.position.copyFrom(p);
        intersection.point.copyFrom(p);

        const normalMatrix = new Matrix3().getNormalMatrix(mesh.matrixWorld);

        const n = face.normal.copy();
        n.applyNormalMatrix(normalMatrix);
        n.multiplyScalar(10);
        n.add(hit.point);

        intersection.normal.copyFrom(face.normal);
        mouseHelper.lookAt(n);

        const positions = line.geometry.getAttribute('position')!;
        positions.setXYZ(0, p.x, p.y, p.z);
        positions.setXYZ(1, n.x, n.y, n.z);
        positions.markUpdated();

        intersection.intersects = true;
    }

    function shoot() {
        position.copyFrom(intersection.point);
        orientation.copyFrom(mouseHelper.rotation);

        if (params.rotate) orientation.z = Math.random() * 2 * Math.PI;

        const scale = params.minScale + Math.random() * (params.maxScale - params.minScale);
        size.set(scale, scale, scale);

        const m = new Mesh(new DecalGeometry(mesh, position, orientation, size), decalMaterial());
        m.renderOrder = decals.length; // give decals a fixed render order

        decals.push(m);

        mesh.attach(m);
    }

    function removeDecals() {
        for (const decal of decals) {
            mesh.remove(decal);
            decal.geometry.dispose();
            decal.material.dispose();
        }
        decals.length = 0;
    }

    const events = new AbortController();
    let downX = 0;
    let downY = 0;
    canvas.addEventListener('pointerdown', event => { downX = event.clientX; downY = event.clientY; }, { signal: events.signal });
    canvas.addEventListener('pointerup', event => {
        // Orbiting moves the pointer; only a click without a drag shoots a decal.
        if (Math.hypot(event.clientX - downX, event.clientY - downY) > 5) return;
        checkIntersection(event);
        if (intersection.intersects) shoot();
    }, { signal: events.signal });
    canvas.addEventListener('pointermove', event => {
        if (event.isPrimary) checkIntersection(event);
    }, { signal: events.signal });

    const panel = examplePanel(canvas);
    addRange(panel, 'minScale', 1, 30, params.minScale, value => { params.minScale = value; }, 0.1);
    addRange(panel, 'maxScale', 1, 30, params.maxScale, value => { params.maxScale = value; }, 0.1);
    addToggle(panel, 'rotate', params.rotate, value => { params.rotate = value; });
    const clear = document.createElement('button');
    clear.type = 'button';
    clear.textContent = 'clear';
    clear.addEventListener('click', removeDecals);
    panel.append(clear);

    return {
        render() {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            renderer.render(scene, camera);
        },
        dispose() {
            events.abort();
            removeDecals();
            panel.remove();
            controls.dispose();
            renderer.dispose();
        },
    };
}
