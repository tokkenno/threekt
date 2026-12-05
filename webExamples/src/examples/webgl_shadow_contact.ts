import {
  Color,
  Mesh,
  MeshBasicMaterial,
  MeshNormalMaterial,
  OrthographicCamera,
  Scene,
  type Texture,
  Uniform,
  Uniforms
} from 'threekt';
import {BoxGeometry, IcosahedronGeometry, PlaneGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {CameraHelper} from 'threekt/helpers';
import {ShaderMaterial, WebGLRenderTarget} from 'threekt/render-gl';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {fullscreenPass} from './fullscreenPass';
import {orbitExample} from './orbitExample';

function blurPass(input: Texture, horizontal: boolean) {
    const stride = new Uniform(0);
    const pass = fullscreenPass(`
        uniform sampler2D source;
        uniform float stride;
        void main() {
            vec2 stepUv = ${horizontal ? 'vec2(stride, 0.0)' : 'vec2(0.0, stride)'};
            const float weights[5] = float[5](0.1633, 0.1531, 0.12245, 0.0918, 0.051);
            vec4 value = weights[0] * texture2D(source, vUv);
            for (int i = 1; i <= 4; i++) {
                vec2 offset = stepUv * float(i);
                value += weights[i] * (texture2D(source, vUv + offset) + texture2D(source, vUv - offset));
            }
            gl_FragColor = value;
        }
    `, new Uniforms().set('source', new Uniform(input)).set('stride', stride));
    return { ...pass, stride };
}

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0.5, 1, 2], [0, 0, 0], 50, 0.1, 100);
    view.scene.background = Color.fromHex(0xffffff);

    const renderer = view.renderer;
    const shadowScene = new Scene();
    const darkness = new Uniform(1);
    const depth = new ShaderMaterial(
        'void main() { gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }',
        'uniform float darkness; void main() { gl_FragColor = vec4(0.0, 0.0, 0.0, (1.0 - gl_FragCoord.z) * darkness); }',
        new Uniforms().set('darkness', darkness),
    );
    depth.depthTest = depth.depthWrite = false;
    const material = new MeshNormalMaterial();
    const geometries = [new BoxGeometry(0.4, 0.4, 0.4), new IcosahedronGeometry(0.3), new TorusKnotGeometry(0.4, 0.05, 256, 24, 1, 3)];
    const objects = geometries.map((geometry, i) => {
        const angle = i * 2 * Math.PI / geometries.length;
        const visible = new Mesh(geometry, material);
        visible.position.set(Math.cos(angle) / 2, 0.1, Math.sin(angle) / 2);
        const caster = new Mesh(geometry, depth);
        caster.position.copyFrom(visible.position);
        view.scene.add(visible);
        shadowScene.add(caster);
        return { visible, caster };
    });

    const size = 512;
    const target = new WebGLRenderTarget(size, size);
    const scratch = new WebGLRenderTarget(size, size);
    const horizontal = blurPass(target.texture, true);
    const vertical = blurPass(scratch.texture, false);
    const camera = new OrthographicCamera(-1.25, 1.25, 1.25, -1.25, 0, 0.3);
    camera.position.y = -0.3;
    camera.rotation.x = Math.PI / 2;
    const helper = new CameraHelper(camera);
    helper.visible = false;
    view.scene.add(helper);

    const ground = new PlaneGeometry(2.5, 2.5);
    const shadow = new MeshBasicMaterial(Color.fromHex(0xffffff), target.texture);
    shadow.transparent = true;
    shadow.depthWrite = false;
    target.texture.repeat.y = -1;
    target.texture.offset.y = 1;
    const shadowPlane = new Mesh(ground, shadow);
    shadowPlane.rotation.x = -Math.PI / 2;
    shadowPlane.position.y = -0.3;
    shadowPlane.renderOrder = 1;
    view.scene.add(shadowPlane);

    const fill = new MeshBasicMaterial();
    fill.transparent = true;
    fill.depthWrite = false;
    const plane = new Mesh(ground, fill);
    plane.rotation.x = -Math.PI / 2;
    plane.position.y = -0.3;
    view.scene.add(plane);

    const panel = examplePanel(canvas);
    let radius = 3.5;
    addRange(panel, 'Blur', 0, 15, radius, value => { radius = value; }, 0.1);
    addRange(panel, 'Darkness', 1, 5, 1, value => { darkness.value = value; }, 0.1);
    addRange(panel, 'Shadow opacity', 0, 1, 1, value => { shadow.opacity = value; });
    addRange(panel, 'Plane opacity', 0, 1, 1, value => { fill.opacity = value; });
    const color = document.createElement('input');
    color.type = 'color'; color.value = '#ffffff'; color.setAttribute('aria-label', 'Plane color');
    color.addEventListener('input', () => fill.color.setStyle(color.value));
    panel.append(color);
    addToggle(panel, 'Show shadow camera', false, value => { helper.visible = value; });

    return view.frame(time => {
        for (const { visible, caster } of objects) {
            visible.rotation.set(time * 0.6, time * 1.2, 0);
            caster.rotation.copyFrom(visible.rotation);
        }
        renderer.setClearColor(Color.fromHex(0x000000), 0);
        renderer.setRenderTarget(target);
        renderer.render(shadowScene, camera);
        for (const amount of [radius, radius * 0.4]) {
            horizontal.stride.value = vertical.stride.value = amount / 256;
            renderer.setRenderTarget(scratch);
            renderer.render(horizontal.scene, horizontal.camera);
            renderer.setRenderTarget(target);
            renderer.render(vertical.scene, vertical.camera);
        }
        renderer.setRenderTarget(null);
    }, () => { panel.remove(); target.dispose(); scratch.dispose(); });
}
