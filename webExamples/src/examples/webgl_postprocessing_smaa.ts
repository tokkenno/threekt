import {Color, Mesh, MeshBasicMaterial, TextureFilter, Uniform, Uniforms} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {Vector2} from 'threekt/math';
import {ShaderMaterial, WebGLRenderTarget} from 'threekt/render-gl';
import areaUrl from './assets/smaa-area.png';
import searchUrl from './assets/smaa-search.png';
import brick from './assets/brick_diffuse.jpg';
import edgesVertex from './shaders/SMAA-edges.vert.glsl?raw';
import edgesFragment from './shaders/SMAA-edges.frag.glsl?raw';
import weightsVertex from './shaders/SMAA-weights.vert.glsl?raw';
import weightsFragment from './shaders/SMAA-weights.frag.glsl?raw';
import blendVertex from './shaders/SMAA-blend.vert.glsl?raw';
import blendFragment from './shaders/SMAA-blend.frag.glsl?raw';
import {addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {fullscreenPass, texturePass} from './fullscreenPass';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [area, search, map] = await Promise.all([areaUrl, searchUrl, brick].map(loadImageTexture));
    for (const texture of [area, search]) {
        texture.flipY = false;
        texture.generateMipmaps = false;
        texture.minFilter = TextureFilter.Linear;
    }
    search.minFilter = search.magFilter = TextureFilter.Nearest;
    const { scene, renderer, controls, camera } = orbitExample(canvas, [0, 0, 370], [0, 0, 0], 70, 1, 1000);
    const geometry = new BoxGeometry(120, 120, 120);
    const wireMaterial = new MeshBasicMaterial();
    wireMaterial.wireframe = true;
    const wire = new Mesh(geometry, wireMaterial);
    const cube = new Mesh(geometry, new MeshBasicMaterial(Color.fromHex(0xffffff), map));
    wire.position.x = -100;
    cube.position.x = 100;
    scene.add(wire);
    scene.add(cube);

    const targets = Array.from({ length: 4 }, () => new WebGLRenderTarget());
    const [color, edges, weights, blended] = targets;
    const resolution = new Vector2();
    function pass(vertex: string, fragment: string, target: WebGLRenderTarget, uniforms: Uniforms) {
        const quad = fullscreenPass('');
        quad.mesh.material = new ShaderMaterial(vertex, fragment, uniforms
            .set('resolution', new Uniform(resolution)).set('tDiffuse', new Uniform(target.texture)));
        quad.mesh.material.depthTest = quad.mesh.material.depthWrite = false;
        return quad;
    }
    const edgePass = pass(edgesVertex, edgesFragment, color, new Uniforms());
    const weightPass = pass(weightsVertex, weightsFragment, edges, new Uniforms()
        .set('tArea', new Uniform(area)).set('tSearch', new Uniform(search)));
    const blendPass = pass(blendVertex, blendFragment, weights, new Uniforms().set('tColor', new Uniform(color.texture)));
    const display = texturePass(color.texture);
    const panel = examplePanel(canvas);
    let enabled = true, animate = true, angle = 0, last = 0;
    addToggle(panel, 'SMAA', true, value => { enabled = value; });
    addToggle(panel, 'Animate', true, value => { animate = value; });
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            if (animate) angle += seconds - last;
            last = seconds;
            wire.rotation.set(angle * 0.3, angle * 0.6, 0);
            cube.rotation.copyFrom(wire.rotation);
            for (const target of targets) target.setSize(canvas.width, canvas.height);
            resolution.set(1 / canvas.width, 1 / canvas.height);
            renderer.setRenderTarget(color);
            renderer.render(scene, camera);
            if (enabled) {
                for (const [quad, target] of [[edgePass, edges], [weightPass, weights], [blendPass, blended]] as const) {
                    renderer.setRenderTarget(target);
                    renderer.render(quad.scene, quad.camera);
                }
            }
            display.input.value = enabled ? blended.texture : color.texture;
            renderer.setRenderTarget(null);
            renderer.render(display.scene, display.camera);
        },
        dispose() { panel.remove(); controls.dispose(); targets.forEach(target => target.dispose()); renderer.dispose(); },
    };
}
