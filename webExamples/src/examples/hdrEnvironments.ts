import {CubeTexture, Mesh, type Scene, Side, type Texture, TextureMapping, Uniform, Uniforms} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {HDRLoader} from 'threekt/loaders-textures';
import {ShaderMaterial} from 'threekt/render-gl';
import {cubeFaces, cubeLookup, loadExampleCubeMap} from './exampleCubeMap';
import {encodeSrgb} from './fullscreenPass';

const pisa = import.meta.glob('./assets/cube/pisaHDR/*.hdr', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;

export async function loadHdr(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`Could not load HDR texture (HTTP ${response.status}).`);
    return new HDRLoader().parse(new Int8Array(await response.arrayBuffer()));
}

export async function loadHdrPisa() {
    return new CubeTexture(await Promise.all(cubeFaces.map(face => loadHdr(pisa[`./assets/cube/pisaHDR/${face}.hdr`]))));
}

export async function loadLdrPisa() {
    const uniforms = await loadExampleCubeMap('pisa');
    return new CubeTexture(cubeFaces.map(face => uniforms.get(face)!.value as Texture));
}

export function equirectangular(texture: Texture) {
    texture.mapping = TextureMapping.EquirectangularReflection;
    return texture;
}

export function addHdrSky(scene: Scene, texture: Texture, radius: number) {
    const uniforms = new Uniforms();
    if (texture instanceof CubeTexture) {
        cubeFaces.forEach((face, index) => uniforms.set(face, new Uniform(texture.images[index])));
    } else {
        uniforms.set('panorama', new Uniform(texture));
    }
    const lookup = texture instanceof CubeTexture ? cubeLookup : `
        uniform sampler2D panorama;
        vec3 sampleCube(vec3 d) {
            d = normalize(d);
            vec2 uv = vec2(atan(d.z, d.x) / 6.28318530718, asin(d.y) / 3.14159265359) + 0.5;
            return texture2D(panorama, uv).rgb;
        }
    `;
    const material = new ShaderMaterial(`
        varying vec3 vWorld;
        void main() {
            vec4 world = modelMatrix * vec4(position, 1.0);
            vWorld = world.xyz;
            gl_Position = projectionMatrix * viewMatrix * world;
        }
    `, `
        varying vec3 vWorld;
        uniform mat4 modelMatrix;
        ${lookup}
        ${encodeSrgb}
        void main() {
            vec3 direction = transpose(mat3(modelMatrix)) * (vWorld - cameraPosition);
            gl_FragColor = vec4(sampleCube(direction), 1.0);
            #include <tonemapping_fragment>
            #ifdef TONE_MAPPING
                gl_FragColor.rgb = encodeSrgb(gl_FragColor.rgb);
            #endif
        }
    `, uniforms);
    material.side = Side.Back;
    material.depthWrite = false;
    const dome = new Mesh(new SphereGeometry(radius, 32, 16), material);
    dome.renderOrder = -1;
    scene.add(dome);
    return dome;
}
