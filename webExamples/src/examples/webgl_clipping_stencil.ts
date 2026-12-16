import {
  AmbientLight,
  Color,
  DirectionalLight,
  Mesh,
  MeshBasicMaterial,
  MeshStandardMaterial,
  OrthographicCamera,
  PerspectiveCamera,
  Scene,
  ShadowMaterial,
  Side,
  StencilFunc,
  StencilOp
} from 'threekt';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {PlaneGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {Plane, Vector3} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';

export function createExample(canvas: HTMLCanvasElement) {
    const scene = new Scene();
    scene.background = Color.fromHex(0x263238);
    const camera = new PerspectiveCamera(36, 1, 1, 100);
    camera.position.set(2, 2, 2);
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    const renderer = new WebGLRenderer(new WebGL2Context(canvas, false, true));
    renderer.localClippingEnabled = true;
    renderer.shadowMap.enabled = true;
    const light = new DirectionalLight(Color.fromHex(0xffffff), 3);
    light.position.set(5, 10, 7.5);
    light.castShadow = true;
    light.shadow.mapSize.setScalar(1024);
    const shadowCamera = light.shadow.camera as OrthographicCamera;
    shadowCamera.left = shadowCamera.bottom = -2;
    shadowCamera.right = shadowCamera.top = 2;
    shadowCamera.updateProjectionMatrix();
    scene.add(light);
    scene.add(new AmbientLight(Color.fromHex(0xffffff), 1.5));

    const planes = [new Vector3(-1, 0, 0), new Vector3(0, -1, 0), new Vector3(0, 0, -1)].map(normal => new Plane(normal));
    const geometry = new TorusKnotGeometry(0.4, 0.15, 220, 60);
    const capGeometry = new PlaneGeometry(4, 4);
    const surface = new MeshStandardMaterial(Color.fromHex(0xffc107));
    surface.metalness = 0.1;
    surface.roughness = 0.75;
    surface.clippingPlanes = planes;
    surface.clipShadows = true;
    surface.shadowSide = Side.Double;
    const knot = new Mesh(geometry, surface);
    knot.renderOrder = 6;
    knot.castShadow = true;
    scene.add(knot);

    const rotating = [knot];
    const panel = examplePanel(canvas);
    let animate = true;
    addToggle(panel, 'Animate', true, value => { animate = value; });
    const caps = planes.map((plane, index) => {
        for (const [side, operation] of [[Side.Back, StencilOp.IncrementWrap], [Side.Front, StencilOp.DecrementWrap]] as const) {
            const material = new MeshBasicMaterial();
            material.side = side;
            material.depthWrite = material.depthTest = material.colorWrite = false;
            material.stencilWrite = true;
            material.clippingPlanes = [plane];
            material.stencilFail = material.stencilZFail = material.stencilZPass = operation;
            const face = new Mesh(geometry, material);
            face.renderOrder = index + 1;
            rotating.push(face);
            scene.add(face);
        }
        const material = new MeshStandardMaterial(Color.fromHex(0xe91e63));
        material.metalness = 0.1;
        material.roughness = 0.75;
        material.clippingPlanes = planes.filter(other => other !== plane);
        material.stencilWrite = true;
        material.stencilFunc = StencilFunc.NotEqual;
        material.stencilFail = material.stencilZFail = material.stencilZPass = StencilOp.Replace;
        const cap = new Mesh(capGeometry, material);
        cap.renderOrder = index + 1.1;
        cap.onAfterRender = () => renderer.clearStencil();
        cap.frustumCulled = false;
        scene.add(cap);
        const helperMaterial = new MeshBasicMaterial(Color.fromHex(0xffffff));
        helperMaterial.side = Side.Double;
        helperMaterial.wireframe = true;
        const helper = new Mesh(new PlaneGeometry(2, 2), helperMaterial);
        helper.visible = false;
        scene.add(helper);
        const axis = 'XYZ'[index];
        addRange(panel, axis + ' constant', -1, 1, 0, value => { plane.constant = value; });
        const slider = panel.querySelector<HTMLInputElement>('label:last-child input')!;
        addToggle(panel, 'Negate ' + axis, false, () => {
            plane.negate();
            slider.valueAsNumber = plane.constant;
            slider.dispatchEvent(new Event('input'));
        });
        addToggle(panel, 'Show ' + axis, false, value => { helper.visible = value; });
        return { plane, cap, helper };
    });

    const groundMaterial = new ShadowMaterial(Color.fromHex(0));
    groundMaterial.opacity = 0.25;
    const ground = new Mesh(new PlaneGeometry(9, 9), groundMaterial);
    ground.rotation.x = -Math.PI / 2;
    ground.position.y = -1;
    ground.receiveShadow = true;
    scene.add(ground);
    const forward = new Vector3(0, 0, 1);
    const outward = new Vector3();
    let angle = 0;
    let previous = 0;
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            if (animate) angle += seconds - previous;
            previous = seconds;
            for (const mesh of rotating) mesh.rotation.set(angle * 0.5, angle * 0.2, 0);
            for (const { plane, cap, helper } of caps) {
                plane.coplanarPoint(cap.position);
                cap.quaternion.setFromUnitVectors(forward, outward.copyFrom(plane.normal).negate());
                helper.position.copyFrom(cap.position);
                helper.quaternion.copyFrom(cap.quaternion);
            }
            controls.update();
            renderer.render(scene, camera);
        },
        dispose() { panel.remove(); controls.dispose(); renderer.dispose(); },
    };
}
