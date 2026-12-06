import {Color, Mesh, MeshPhongMaterial, PointLight, Uniform, Uniforms, Wrapping} from 'threekt';
import {IcosahedronGeometry, PlaneGeometry} from 'threekt/geometry';
import {Plane, Vector3} from 'threekt/math';
import {ShaderMaterial, WebGLRenderTarget} from 'threekt/render-gl';
import mapUrl from './assets/waterdudv.jpg';
import {fitPerspective} from './fitPerspective';
import {encodeSrgb} from './fullscreenPass';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const dudv = await loadImageTexture(mapUrl);
    dudv.wrapS = dudv.wrapT = Wrapping.Repeat;
    const { scene, renderer, controls, camera } = orbitExample(canvas, [0, 75, 160], [0, 40, 0], 45, 1, 500);
    controls.minDistance = 10;
    controls.maxDistance = 400;
    const walls = new PlaneGeometry(100.1, 100.1);
    for (const [color, x, y, z, rx, ry] of [
        [0xffffff, 0, 100, 0, Math.PI / 2, 0], [0xffffff, 0, 0, 0, -Math.PI / 2, 0],
        [0x7f7fff, 0, 50, -50, 0, 0], [0x00ff00, 50, 50, 0, 0, -Math.PI / 2],
        [0xff0000, -50, 50, 0, 0, Math.PI / 2],
    ]) {
        const wall = new Mesh(walls, new MeshPhongMaterial(Color.fromHex(color)));
        wall.position.set(x, y, z);
        wall.rotation.set(rx, ry, 0);
        scene.add(wall);
    }
    const sphereMaterial = new MeshPhongMaterial();
    sphereMaterial.emissive.setHex(0x333333);
    sphereMaterial.flatShading = true;
    const sphere = new Mesh(new IcosahedronGeometry(5, 0), sphereMaterial);
    scene.add(sphere);
    for (const [color, x, y, z, power] of [
        [0xe7e7e7, 0, 60, 0, 2.5], [0x00ff00, 550, 50, 0, 0.5], [0xff0000, -550, 50, 0, 0.5], [0xbbbbfe, 0, 50, 550, 0.5],
    ]) {
        const light = new PointLight(Color.fromHex(color), power, x === 0 && z === 0 ? 250 : 1000, 0);
        light.position.set(x, y, z);
        scene.add(light);
    }
    const target = new WebGLRenderTarget();
    const clip = [new Plane(new Vector3(0, 0, -1))];
    const time = new Uniform(0);
    const water = new Mesh(new PlaneGeometry(90, 90), new ShaderMaterial(`
        varying vec2 vUv;
        varying vec4 vClip;
        void main() {
            vUv = uv;
            vClip = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
            gl_Position = vClip;
        }
    `, `
        varying vec2 vUv;
        varying vec4 vClip;
        uniform sampler2D capture, dudv;
        uniform float time;
        ${encodeSrgb}
        void main() {
            vec2 coords = vClip.xy / vClip.w * 0.5 + 0.5;
            vec2 first = texture2D(dudv, vec2(vUv.x + time * 0.03, vUv.y)).rg * 0.1;
            vec2 shift = (texture2D(dudv, vUv + first + vec2(0.0, time * 0.03)).rg * 2.0 - 1.0) * 0.035;
            vec3 color = texture2D(capture, clamp(coords + shift, 0.002, 0.998)).rgb;
            gl_FragColor = vec4(encodeSrgb(color * 0.72), 1.0);
        }
    `, new Uniforms().set('capture', new Uniform(target.texture)).set('dudv', new Uniform(dudv)).set('time', time)));
    water.position.y = 50;
    scene.add(water);
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            sphere.position.set(Math.cos(seconds) * 30, Math.abs(Math.cos(seconds * 2)) * 20 + 5, Math.sin(seconds) * 30);
            sphere.rotation.set(0, Math.PI / 2 - seconds, seconds * 8);
            time.value = seconds;
            target.setSize(canvas.width, canvas.height);
            water.visible = false;
            renderer.setRenderTarget(target);
            renderer.clippingPlanes = clip;
            try { renderer.render(scene, camera); }
            finally {
                renderer.clippingPlanes = [];
                renderer.setRenderTarget(null);
                water.visible = true;
            }
            renderer.render(scene, camera);
        },
        dispose() { target.dispose(); controls.dispose(); renderer.dispose(); },
    };
}
