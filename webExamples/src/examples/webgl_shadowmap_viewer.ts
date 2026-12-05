import {
  AmbientLight,
  Color,
  DirectionalLight,
  Mesh,
  MeshPhongMaterial,
  OrthographicCamera,
  PerspectiveCamera,
  SpotLight,
  Uniform,
  Uniforms
} from 'threekt';
import {BoxGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {CameraHelper} from 'threekt/helpers';
import {Vector4} from 'threekt/math';
import {ShadowMapType} from 'threekt/render-gl';
import {fitPerspective} from './fitPerspective';
import {fullscreenPass} from './fullscreenPass';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 15, 35], [0, 2, 0], 45, 1, 1000);
    const { renderer } = view;
    renderer.shadowMap.enabled = true;
    renderer.shadowMap.type = ShadowMapType.Basic;
    view.scene.add(new AmbientLight(Color.fromHex(0x404040), 3));

    const spot = new SpotLight(Color.fromHex(0xffffff), 500, 0, Math.PI / 5, 0.3);
    spot.position.set(10, 10, 5);
    spot.castShadow = true;
    spot.shadow.mapSize.setScalar(1024);
    const perspective = spot.shadow.camera as PerspectiveCamera;
    perspective.near = 8;
    perspective.far = 30;
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 3);
    sun.position.y = 10;
    sun.castShadow = true;
    sun.shadow.mapSize.setScalar(1024);
    const orthographic = sun.shadow.camera as OrthographicCamera;
    orthographic.near = 1;
    orthographic.far = 10;
    orthographic.left = orthographic.bottom = -15;
    orthographic.right = orthographic.top = 15;
    const helpers = [new CameraHelper(perspective), new CameraHelper(orthographic)];
    for (const object of [spot, sun, ...helpers]) view.scene.add(object);

    const red = new MeshPhongMaterial(Color.fromHex(0xff0000));
    red.shininess = 150;
    red.specular.setHex(0x222222);
    const knot = new Mesh(new TorusKnotGeometry(25, 8, 75, 20), red);
    knot.scale.setScalar(1 / 18);
    knot.position.y = 3;
    const cube = new Mesh(new BoxGeometry(3, 3, 3), red);
    cube.position.set(8, 3, 8);
    const ground = new Mesh(new BoxGeometry(30, 0.45, 30), new MeshPhongMaterial(Color.fromHex(0xa0adaf)));
    for (const mesh of [knot, cube, ground]) {
        mesh.castShadow = mesh !== ground;
        mesh.receiveShadow = true;
        view.scene.add(mesh);
    }

    const texture = new Uniform(null);
    const directionalBounds = new Vector4();
    const spotBounds = new Vector4();
    const projection = new Vector4(perspective.near, perspective.far, 0, 0);
    const overlay = fullscreenPass(`
        uniform sampler2D depthAtlas;
        uniform vec4 directionalBounds, spotBounds;
        uniform vec4 projection;
        void main() {
            if (abs(vUv.x - 0.5) <= projection.z) discard;
            bool perspective = vUv.x > 0.5;
            vec4 bounds = perspective ? spotBounds : directionalBounds;
            vec2 uv = vec2(perspective
                ? (vUv.x - 0.5 - projection.z) / (0.5 - projection.z)
                : vUv.x / (0.5 - projection.z), vUv.y);
            float depth = texture2D(depthAtlas, bounds.xy + uv * bounds.zw).r;
            if (perspective) depth = projection.x * depth / (projection.y - (projection.y - projection.x) * depth);
            gl_FragColor = vec4(vec3(1.0 - depth), 1.0);
        }
    `, new Uniforms().set('depthAtlas', texture)
        .set('directionalBounds', new Uniform(directionalBounds)).set('spotBounds', new Uniform(spotBounds))
        .set('projection', new Uniform(projection)));
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, view.camera, renderer)) return;
            knot.rotation.set(seconds * 0.25, seconds * 2, seconds);
            cube.rotation.set(seconds * 0.25, seconds * 2, seconds);
            view.controls.update();
            renderer.render(view.scene, view.camera);
            helpers.forEach(helper => helper.update());
            const size = Math.floor(canvas.clientWidth * 0.15);
            const depth = renderer.shadowMap.getDepthView(sun, directionalBounds);
            if (!depth || !renderer.shadowMap.getDepthView(spot, spotBounds)) return;
            texture.value = depth;
            projection.z = 5 / (2 * size + 10);
            renderer.autoClear = false;
            try {
                renderer.setViewport(10, canvas.clientHeight - size - 10, 2 * size + 10, size);
                renderer.render(overlay.scene, overlay.camera);
            } finally {
                renderer.resetViewport();
                renderer.autoClear = true;
            }
        },
        dispose() { view.controls.dispose(); renderer.dispose(); },
    };
}
