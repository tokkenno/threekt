import {
  Color,
  DirectionalLight,
  HemisphereLight,
  InstancedMesh,
  Mesh,
  MeshBasicMaterial,
  MeshPhongMaterial,
  Object3D,
  Scene
} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {GLSLVersion, RawShaderMaterial, RenderTargetType, WebGLRenderTarget} from 'threekt/render-gl';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 0, 1000]);
    view.camera.far = 4000;
    view.camera.updateProjectionMatrix();
    view.scene.background = Color.fromHex(0xffffff);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x555555), 2));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 2);
    sun.position.set(1, 2, 3);
    view.scene.add(sun);
    const geometry = new BoxGeometry(1, 1, 1);
    const count = 5000;
    const boxes = new InstancedMesh(geometry, new MeshPhongMaterial(), count);
    const idMaterial = new RawShaderMaterial(`
        in vec3 position;
        in mat4 instanceMatrix;
        uniform mat4 projectionMatrix, modelViewMatrix;
        flat out int objectId;
        void main() {
            objectId = gl_InstanceID + 1;
            gl_Position = projectionMatrix * modelViewMatrix * instanceMatrix * vec4(position,1.0);
        }
    `, `
        precision highp float;
        precision highp int;
        flat in int objectId;
        out vec4 color;
        void main() { color = vec4(float(objectId),0.0,0.0,1.0); }
    `);
    idMaterial.glslVersion = GLSLVersion.GLSL3;
    const ids = new InstancedMesh(geometry, idMaterial, count);
    const picking = new Scene();
    picking.add(ids);
    view.scene.add(boxes);
    const transforms = Array.from({length: count}, (_, i) => {
        const transform = new Object3D();
        transform.position.set((Math.random() - 0.5) * 800, (Math.random() - 0.5) * 800, (Math.random() - 0.5) * 800);
        transform.rotation.set(Math.random() * Math.PI, Math.random() * Math.PI, Math.random() * Math.PI);
        transform.scale.set(10 + Math.random() * 25, 10 + Math.random() * 25, 10 + Math.random() * 25);
        transform.updateMatrix();
        boxes.setMatrixAt(i, transform.matrix);
        ids.setMatrixAt(i, transform.matrix);
        boxes.setColorAt(i, new Color(1, 1, 1).setHSL(Math.random(), 0.65, 0.5));
        return transform;
    });
    const highlight = new Mesh(geometry, new MeshBasicMaterial(Color.fromHex(0xffff00)));
    highlight.visible = false;
    view.scene.add(highlight);
    const target = new WebGLRenderTarget(1, 1, RenderTargetType.Float);
    const pixel = new Float32Array(4);
    let cursor: PointerEvent | undefined;
    function move(event: PointerEvent) { cursor = event; }
    function leave() { cursor = undefined; }
    canvas.addEventListener('pointermove', move);
    canvas.addEventListener('pointerleave', leave);
    return view.frame(() => {
        highlight.visible = false;
        if (!cursor) return;
        const bounds = canvas.getBoundingClientRect();
        const x = Math.floor(cursor.clientX - bounds.left), y = Math.floor(cursor.clientY - bounds.top);
        if (x < 0 || y < 0 || x >= canvas.clientWidth || y >= canvas.clientHeight) return;
        view.camera.setViewOffset(canvas.clientWidth, canvas.clientHeight, x, y, 1, 1);
        view.renderer.setRenderTarget(target);
        view.renderer.render(picking, view.camera);
        view.renderer.readRenderTargetPixels(target, 0, 0, 1, 1, pixel);
        view.renderer.setRenderTarget(null);
        view.camera.clearViewOffset();
        const transform = transforms[Math.round(pixel[0]) - 1];
        if (transform) {
            highlight.position.set(transform.position.x, transform.position.y, transform.position.z);
            highlight.quaternion.set(transform.quaternion.x, transform.quaternion.y, transform.quaternion.z, transform.quaternion.w);
            highlight.scale.set(transform.scale.x + 1, transform.scale.y + 1, transform.scale.z + 1);
            highlight.visible = true;
        }
    }, () => {
        target.dispose();
        canvas.removeEventListener('pointermove', move);
        canvas.removeEventListener('pointerleave', leave);
    });
}
