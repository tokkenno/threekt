import {Color, Mesh, Side, Uniform, Uniforms} from 'threekt';
import {ShaderMaterial, ToneMapping} from 'threekt/render-gl';
import model from './assets/gallery-20/ShaderBall2.glb?url';
import jade from './assets/gallery-20/jade.jpg';
import mask from './assets/gallery-20/shaderball_ds.jpg';
import noise from './assets/gallery-20/noise.png';
import hdr from './assets/gallery-20/lobe.hdr?url';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {addHdrSky, loadHdr} from './hdrEnvironments';
import {loadGltf} from './loadGltf';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{scene}, map, dissolveMap, noiseMap, environment] =
        await Promise.all([loadGltf(model), loadImageTexture(jade), loadImageTexture(mask), loadImageTexture(noise), loadHdr(hdr)]);
    const view = orbitExample(canvas, [0.85, 0.6, 0.85], [0, 0.4, 0], 45, 0.01, 30);
    view.renderer.toneMapping = ToneMapping.Neutral;
    addHdrSky(view.scene, environment, 20);
    const enabled = new Uniform(1), dissolve = new Uniform(0), threshold = new Uniform(0.2), debug = new Uniform(0);
    const useNoise = new Uniform(1);
    const vertex = `
        varying vec2 vUv;
        varying vec3 vNormal;
        void main() {
            vUv = uv;
            vNormal = normalMatrix * normal;
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0);
        }
    `;
    let part = 0;
    scene.traverse(object => {
        if (!(object instanceof Mesh)) return;
        const shell = part++ === 0;
        const material = new ShaderMaterial(vertex, `
            #define SHELL ${shell ? 1 : 0}
            varying vec2 vUv;
            varying vec3 vNormal;
            uniform sampler2D jade, dissolveMap, noiseMap;
            uniform float enabled, dissolve, threshold, debug, useNoise;
            float hash(vec2 p) { return fract(sin(dot(p,vec2(12.9898,78.233)))*43758.5453); }
            void main() {
                vec2 tile = vUv * 20.0;
                vec2 cell = floor(tile);
                vec2 p = fract(tile);
                float random = mix(hash(cell), texture2D(noiseMap, fract(cell / 64.0)).r, useNoise);
                vec2 offset = vec2(random, fract(random * 31.7));
                vec3 plain = texture2D(jade,p).rgb;
                vec3 shifted = texture2D(jade,fract(p+offset)).rgb;
                float field = texture2D(dissolveMap,vUv).g;
                float transition = field - dissolve;
                if (SHELL == 1 && transition < 0.0) discard;
                vec3 tint = SHELL == 1 ? mix(plain,shifted,enabled) : vec3(.29,.32,.37);
                if (SHELL == 1 && dissolve > 0.0) tint = mix(vec3(1.0,0.3,0.04),tint,smoothstep(0.0,threshold,transition));
                if (debug > 0.5 && SHELL == 1) tint = vec3(random);
                float light = .42 + .58 * abs(dot(normalize(vNormal),normalize(vec3(.3,.7,1.0))));
                gl_FragColor = vec4(tint*light,1.0);
            }
        `, new Uniforms().set('jade', new Uniform(map)).set('dissolveMap', new Uniform(dissolveMap))
            .set('noiseMap', new Uniform(noiseMap)).set('enabled', enabled).set('dissolve', dissolve)
            .set('threshold', threshold).set('debug', debug).set('useNoise', useNoise));
        material.side = Side.Double;
        object.material = material;
    });
    view.scene.add(scene);
    view.scene.background = Color.fromHex(0x21242a);
    const panel = examplePanel(canvas);
    addToggle(panel, 'Random UVs', true, value => { enabled.value = Number(value); });
    addToggle(panel, 'Noise texture', true, value => { useNoise.value = Number(value); });
    addToggle(panel, 'Show noise', false, value => { debug.value = Number(value); });
    addRange(panel, 'Dissolve', 0, 1, 0, value => { dissolve.value = value; });
    addRange(panel, 'Edge width', 0.01, 0.5, 0.2, value => { threshold.value = value; });
    return view.frame(undefined, () => panel.remove());
}
