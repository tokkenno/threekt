import {Uniform, Uniforms} from 'threekt';
import {Vector2} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import srgb from './assets/gallery-20/logo_srgb.png';
import p3 from './assets/gallery-20/logo_p3.png';
import {addRange, examplePanel} from './exampleControls';
import {encodeSrgb, fullscreenPass} from './fullscreenPass';
import {loadImageTexture} from './loadImageTexture';

export async function createExample(canvas: HTMLCanvasElement) {
    const [left, right] = await Promise.all([loadImageTexture(srgb), loadImageTexture(p3)]);
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const gl = canvas.getContext('webgl2')!;
    gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
    const gamut = matchMedia('(color-gamut: p3)');
    const split = new Uniform(0.5), displayP3 = new Uniform(0), aspect = new Uniform(new Vector2(1, 1));
    const panel = examplePanel(canvas);
    const status = document.createElement('span');
    panel.append(status);
    addRange(panel, 'sRGB / Display P3 divider', 0, 1, 0.5, value => { split.value = value; });
    function outputSpace() {
        const supported = gamut.matches && 'drawingBufferColorSpace' in gl;
        if ('drawingBufferColorSpace' in gl) gl.drawingBufferColorSpace = supported ? 'display-p3' : 'srgb';
        displayP3.value = Number(supported);
        status.textContent = supported ? 'Display P3 output' : 'sRGB output';
    }
    outputSpace();
    gamut.addEventListener('change', outputSpace);
    const pass = fullscreenPass(`
        uniform sampler2D srgbLogo, p3Logo;
        uniform vec2 aspect;
        uniform float split, displayP3;
        ${encodeSrgb}
        vec3 decode(vec3 encoded) {
            return mix(encoded/12.92,pow((encoded+0.055)/1.055,vec3(2.4)),step(vec3(0.04045),encoded));
        }
        void main() {
            vec2 uv = (vUv-.5)*aspect+.5;
            if (any(lessThan(uv,vec2(0.0))) || any(greaterThan(uv,vec2(1.0)))) {
                gl_FragColor=vec4(.10,.10,.10,1.0);
                return;
            }
            bool srgb = vUv.x < split;
            vec4 value = srgb ? texture2D(srgbLogo,uv) : texture2D(p3Logo,uv);
            vec3 linear = decode(value.rgb);
            if (srgb && displayP3 > .5) linear = mat3(.822593,.033200,.017085,.177534,.966784,.072396,0.0,0.0,.910302) * linear;
            if (!srgb && displayP3 < .5) linear = mat3(1.224745,-.042058,-.019642,-.224904,1.042081,-.078655,0.0,0.0,1.098537) * linear;
            gl_FragColor = vec4(mix(vec3(.10),encodeSrgb(max(linear,0.0)),value.a),1.0);
            if (abs(vUv.x-split)<.0015) gl_FragColor.rgb = vec3(.8);
        }
    `, new Uniforms().set('srgbLogo', new Uniform(left)).set('p3Logo', new Uniform(right))
        .set('split', split).set('displayP3', displayP3).set('aspect', aspect));
    return {
        render() {
            const w = canvas.clientWidth, h = canvas.clientHeight;
            if (!w || !h) return;
            renderer.setSize(w, h);
            const ratio = w / h;
            (aspect.value as Vector2).set(Math.max(1, ratio) * 1.15, Math.max(1, 1 / ratio) * 1.15);
            renderer.render(pass.scene, pass.camera);
        },
        dispose() { gamut.removeEventListener('change', outputSpace); panel.remove(); renderer.dispose(); },
    };
}
