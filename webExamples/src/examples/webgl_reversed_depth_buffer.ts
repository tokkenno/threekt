import {Color, Group, Mesh, MeshBasicMaterial, PerspectiveCamera, Scene, Side, Uniform, Uniforms} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {Vector3} from 'threekt/math';
import {ShaderMaterial, WebGL2Context, WebGLRenderer, WebGLRenderTarget} from 'threekt/render-gl';
import {examplePanel} from './exampleControls';
import {fullscreenPass} from './fullscreenPass';

export function createExample(canvas: HTMLCanvasElement) {
    const context = new WebGL2Context(canvas);
    const gl = canvas.getContext('webgl2')!;
    const storage = context.renderbufferStorage.bind(context);
    // The sample compares precision with a floating-point attachment.
    context.renderbufferStorage = (target, format, width, height) =>
        storage(target, format === gl.DEPTH_COMPONENT24 ? gl.DEPTH_COMPONENT32F : format, width, height);
    const renderer = new WebGLRenderer(context);
    const names = ['Standard', 'Logarithmic', 'Reversed'];
    const targets = names.map(() => new WebGLRenderTarget());
    const camera = new PerspectiveCamera(72, 1, 5, 9999);
    camera.position.z = 12;
    const scene = new Scene();
    const logarithmic = new Scene();
    const geometry = new PlaneGeometry(2, 2);
    const shades = [0xff0000, 0x00ff00];
    const standardMaterials = shades.map(hex => new MeshBasicMaterial(Color.fromHex(hex)));
    const logarithmicMaterials = shades.map(hex => new ShaderMaterial(`
        varying float vDepth;
        void main() {
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
            vDepth = 1.0 + gl_Position.w;
        }
    `, `
        uniform vec3 tint;
        varying float vDepth;
        void main() {
            gl_FragDepth = log2(max(1e-6, vDepth)) / log2(10000.0);
            gl_FragColor = vec4(tint, 1.0);
        }
    `, new Uniforms().set('tint', new Uniform(Color.fromHex(hex)))));
    const planes: Group[] = [];
    for (let i = 0; i < 5; i++) {
        const z = -800 * i, scale = 1 + 50 * i;
        for (const [view, materials] of [[scene, standardMaterials], [logarithmic, logarithmicMaterials]] as const) {
            const group = new Group();
            group.position.set(0, (4 - 0.2 * z) * (i - 1.5), z);
            group.scale.setScalar(scale);
            for (let side = 0; side < 2; side++) {
                materials[side].side = Side.Double;
                const plane = new Mesh(geometry, materials[side]);
                plane.position.set(side - 0.5, 0, side ? -0.0001 : 0.0001);
                group.add(plane);
            }
            view.add(group);
            planes.push(group);
        }
    }
    const display = fullscreenPass(`
        uniform sampler2D standardView, logView, reverseView;
        void main() {
            vec2 uv = vec2(fract(vUv.x * 3.0), vUv.y);
            gl_FragColor = vUv.x < 1.0 / 3.0 ? texture2D(standardView, uv)
                : vUv.x < 2.0 / 3.0 ? texture2D(logView, uv) : texture2D(reverseView, uv);
        }
    `, new Uniforms().set('standardView', new Uniform(targets[0].texture))
        .set('logView', new Uniform(targets[1].texture)).set('reverseView', new Uniform(targets[2].texture)));
    const axis = new Vector3();
    const panel = examplePanel(canvas);
    panel.textContent = names.join('  |  ');
    return {
        render(seconds: number) {
            const { clientWidth, clientHeight } = canvas;
            if (!clientWidth || !clientHeight) return;
            if (canvas.width !== clientWidth || canvas.height !== clientHeight) renderer.setSize(clientWidth, clientHeight);
            const width = Math.max(1, Math.floor(clientWidth / 3));
            camera.aspect = width / clientHeight;
            axis.set(Math.sin(seconds), Math.cos(seconds), 0);
            for (const plane of planes) plane.quaternion.setFromAxisAngle(axis, Math.PI / 6);
            targets.forEach((target, i) => {
                camera.reversedDepth = i === 2;
                camera.updateProjectionMatrix();
                target.setSize(width, clientHeight);
                renderer.setRenderTarget(target);
                renderer.render(i === 1 ? logarithmic : scene, camera);
            });
            renderer.setRenderTarget(null);
            renderer.render(display.scene, display.camera);
        },
        dispose() { panel.remove(); targets.forEach(target => target.dispose()); renderer.dispose(); },
    };
}
