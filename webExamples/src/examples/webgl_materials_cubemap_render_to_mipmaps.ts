import {CubeCamera, CubeTexture, Mesh, Scene, Side, type Texture, Uniform, Uniforms} from 'threekt';
import {BoxGeometry, SphereGeometry} from 'threekt/geometry';
import {PMREMGenerator, ShaderMaterial, WebGLCubeRenderTarget} from 'threekt/render-gl';
import {cubeFaces, loadExampleCubeMap} from './exampleCubeMap';
import {addRange, examplePanel} from './exampleControls';
import {encodeSrgb} from './fullscreenPass';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const faces = await loadExampleCubeMap('Park3Med');
    const cube = new CubeTexture(cubeFaces.map(name => faces.get(name)!.value as Texture));
    const view = orbitExample(canvas, [0, 0, 500], [0, 0, 0], 50, 1, 10_000);
    view.controls.minPolarAngle = Math.PI / 4;
    view.controls.maxPolarAngle = Math.PI / 1.5;
    const generator = new PMREMGenerator(view.renderer);
    const source = generator.fromCubemap(cube, 128);
    generator.dispose();

    const size = 512;
    const levels = Math.floor(Math.log2(size)) + 1;
    const mipmaps = new WebGLCubeRenderTarget(view.context, size, levels, true, false);
    const index = new Uniform(0);
    const filter = new ShaderMaterial(
        `
            varying vec3 direction;
            void main() {
                direction = position;
                gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
            }
        `,
        `
            uniform highp samplerCube environment;
            uniform float mipIndex;
            varying vec3 direction;
            void main() {
                vec3 tint = vec3(1.0, 0.0, 0.0);
                if (mipIndex == 0.0) tint = vec3(1.0);
                else if (mipIndex == 1.0) tint = vec3(0.0, 0.0, 1.0);
                else if (mipIndex == 2.0) tint = vec3(0.0, 1.0, 1.0);
                else if (mipIndex == 3.0) tint = vec3(0.0, 1.0, 0.0);
                else if (mipIndex == 4.0) tint = vec3(1.0, 1.0, 0.0);
                gl_FragColor = textureLod(environment, normalize(direction), 0.0) * vec4(tint, 1.0);
            }
        `,
        new Uniforms().set('environment', new Uniform(source.texture)).set('mipIndex', index),
    );
    filter.side = Side.Back;
    const filterScene = new Scene();
    const box = new BoxGeometry(5, 5, 5);
    filterScene.add(new Mesh(box, filter));
    const camera = new CubeCamera(1, 10);
    for (const face of [
        CubeCamera.Face.PositiveX, CubeCamera.Face.NegativeX, CubeCamera.Face.PositiveY,
        CubeCamera.Face.NegativeY, CubeCamera.Face.PositiveZ, CubeCamera.Face.NegativeZ,
    ]) camera.getCamera(face).rotateZ(Math.PI);
    for (let level = 0; level < levels; level++) {
        index.value = level;
        view.renderer.renderCube(filterScene, camera, mipmaps, level);
    }
    filter.dispose();
    box.dispose();

    const selected = new Uniform(2);
    const geometry = new SphereGeometry(100, 128, 128);
    const materials = [source.texture, mipmaps.texture].map((texture, side) => new ShaderMaterial(
        `
            varying vec3 reflected;
            void main() {
                vec3 worldPosition = (modelMatrix * vec4(position, 1.0)).xyz;
                vec3 worldNormal = normalize(mat3(modelMatrix) * normal);
                reflected = reflect(normalize(worldPosition - cameraPosition), worldNormal);
                gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
            }
        `,
        `
            uniform highp samplerCube environment;
            uniform float mipIndex;
            varying vec3 reflected;
            ${encodeSrgb}
            void main() {
                gl_FragColor = vec4(encodeSrgb(textureLod(environment, normalize(reflected), mipIndex).rgb), 1.0);
            }
        `,
        new Uniforms().set('environment', new Uniform(texture)).set('mipIndex', side === 0 ? new Uniform(0) : selected),
    ));
    for (const [side, material] of materials.entries()) {
        const sphere = new Mesh(geometry, material);
        sphere.position.x = side === 0 ? -100 : 100;
        view.scene.add(sphere);
    }
    const panel = examplePanel(canvas);
    addRange(panel, 'Mip level', 0, levels - 1, 2, level => { selected.value = level; }, 1);
    return view.frame(undefined, () => {
        panel.remove();
        source.dispose();
        mipmaps.dispose();
        cube.images.forEach(face => face.dispose());
        geometry.dispose();
        materials.forEach(material => material.dispose());
    });
}
