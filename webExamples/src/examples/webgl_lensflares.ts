import {
  Blending,
  Color,
  CoreVector3,
  DirectionalLight,
  Fog,
  InstancedMesh,
  MeshPhongMaterial,
  Object3D,
  PerspectiveCamera,
  PointLight,
  Scene,
  Uniform,
  Uniforms
} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {Vector2, Vector3, Vector4} from 'threekt/math';
import {WebGL2Context, WebGLRenderer, WebGLRenderTarget} from 'threekt/render-gl';
import glowUrl from './assets/lensflare/lensflare0.png';
import ringUrl from './assets/lensflare/lensflare3.png';
import {fitPerspective} from './fitPerspective';
import {flyCamera} from './flyCamera';
import {fullscreenPass, texturePass} from './fullscreenPass';
import {loadImageTexture} from './loadImageTexture';

export async function createExample(canvas: HTMLCanvasElement) {
    const [glow, ring] = await Promise.all([glowUrl, ringUrl].map(loadImageTexture));
    const camera = new PerspectiveCamera(40, 1, 1, 15000);
    camera.position.z = 250;
    const scene = new Scene();
    const background = new Color(0, 0, 0).setHSL(0.51, 0.4, 0.01);
    scene.background = background;
    scene.fog = new Fog(background, 3500, 15000);
    const boxes = new InstancedMesh(new BoxGeometry(250, 250, 250), new MeshPhongMaterial(), 3000);
    const transform = new Object3D();
    for (let i = 0; i < boxes.count; i++) {
        transform.position.set((Math.random() * 2 - 1) * 8000, (Math.random() * 2 - 1) * 8000, (Math.random() * 2 - 1) * 8000);
        transform.rotation.set(Math.random() * Math.PI, Math.random() * Math.PI, Math.random() * Math.PI);
        transform.updateMatrix();
        boxes.setMatrixAt(i, transform.matrix);
    }
    scene.add(boxes);
    const sun = new DirectionalLight(new Color(0, 0, 0).setHSL(0.1, 0.7, 0.5), 0.15);
    sun.position.y = -1;
    scene.add(sun);
    const target = new WebGLRenderTarget(1, 1, undefined, true, true);
    const display = texturePass(target.texture);
    const overlay = new Scene();
    const pixel = new Vector2();
    const projected = new Vector3();
    const lights = [
        [0.55, 0.9, 0.5, 5000, 0, -1000], [0.08, 0.8, 0.5, 0, 0, -1000], [0.995, 0.5, 0.9, 5000, 5000, -1000],
    ].map(([h, s, l, x, y, z]) => {
        const color = new Color(0, 0, 0).setHSL(h, s, l);
        const light = new PointLight(color, 1.5, 2000, 0);
        light.position.set(x, y, z);
        scene.add(light);
        const source = new Vector3();
        const elements = [[700, 0], [60, 0.6], [70, 0.7], [120, 0.9], [70, 1]].map(([size, distance], index) => {
            const rect = new Vector4();
            const flare = fullscreenPass(`
                uniform sampler2D sprite, depthBuffer;
                uniform vec3 source;
                uniform vec2 pixel;
                uniform vec4 rect;
                uniform vec3 tint;
                void main() {
                    vec2 local = (vUv - rect.xy) / rect.zw + 0.5;
                    if (any(lessThan(local, vec2(0.0))) || any(greaterThan(local, vec2(1.0)))) discard;
                    float visibility = 0.0;
                    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
                        float depth = texture2D(depthBuffer, source.xy + vec2(float(x), float(y)) * pixel * 4.0).r;
                        visibility += step(source.z - 0.00002, depth);
                    }
                    vec4 texel = texture2D(sprite, local);
                    gl_FragColor = vec4(texel.rgb * tint, texel.a * visibility / 9.0);
                }
            `, new Uniforms().set('sprite', new Uniform(index ? ring : glow))
                .set('depthBuffer', new Uniform(target.depthTexture)).set('source', new Uniform(source))
                .set('pixel', new Uniform(pixel)).set('rect', new Uniform(rect))
                .set('tint', new Uniform(index ? new Color(1, 1, 1) : color)));
            flare.material.transparent = true;
            flare.material.blending = Blending.Additive;
            overlay.add(flare.mesh);
            return { mesh: flare.mesh, size, distance, rect };
        });
        return { light, source, elements };
    });
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const controls = flyCamera(canvas, camera, 2500, true);
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update(seconds);
            target.setSize(canvas.width, canvas.height);
            pixel.set(1 / canvas.width, 1 / canvas.height);
            renderer.setRenderTarget(target);
            renderer.render(scene, camera);
            renderer.setRenderTarget(null);
            renderer.render(display.scene, display.camera);
            for (const { light, source, elements } of lights) {
                projected.copyFrom(light.position);
                CoreVector3.project(projected, camera);
                source.copyFrom(projected).multiplyScalar(0.5).addScalar(0.5);
                for (const { mesh, size, distance, rect } of elements) {
                    mesh.visible = Math.abs(projected.x) < 1 && Math.abs(projected.y) < 1 && Math.abs(projected.z) < 1;
                    rect.set(source.x + (1 - 2 * source.x) * distance, source.y + (1 - 2 * source.y) * distance,
                        size * pixel.x, size * pixel.y);
                }
            }
            renderer.autoClear = false;
            renderer.render(overlay, display.camera);
            renderer.autoClear = true;
        },
        dispose() { controls.dispose(); target.dispose(); renderer.dispose(); },
    };
}
