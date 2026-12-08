import {Color, Mesh, Uniform, Uniforms, Wrapping} from 'threekt';
import {TorusKnotGeometry} from 'threekt/geometry';
import {GLSLVersion, ShaderMaterial, WebGLRenderTarget} from 'threekt/render-gl';
import wood from './assets/hardwood2_diffuse.jpg';
import {fitPerspective} from './fitPerspective';
import {fullscreenPass} from './fullscreenPass';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const diffuse = await loadImageTexture(wood);
    diffuse.wrapS = diffuse.wrapT = Wrapping.Repeat;
    const view = orbitExample(canvas,[0,0,3.8],[0,0,0],70,0.1,50);
    view.scene.background = Color.fromHex(0x222222);
    const target = new WebGLRenderTarget(1,1,undefined,true,false,2);
    const geometry = new TorusKnotGeometry(1,0.3,128,32);
    const material = new ShaderMaterial(`
        varying vec2 texcoord;
        varying vec3 viewNormal;
        void main() {
            texcoord = uv * vec2(5.0, 0.5);
            viewNormal = normalMatrix * normal;
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0);
        }
    `, `
        uniform sampler2D diffuse;
        varying vec3 viewNormal;
        varying vec2 texcoord;
        layout(location=0) out vec4 color;
        layout(location=1) out vec4 normalOut;
        void main() {
            color = texture2D(diffuse,texcoord);
            normalOut = vec4(normalize(viewNormal)*.5+.5,1.0);
        }
    `,new Uniforms().set('diffuse',new Uniform(diffuse)));
    material.glslVersion = GLSLVersion.GLSL3;
    const mesh = new Mesh(geometry,material);
    view.scene.add(mesh);
    const pass = fullscreenPass(`
        uniform sampler2D colors, normals;
        void main() {
            vec2 uv = vec2(fract(vUv.x*2.0),vUv.y);
            gl_FragColor = vUv.x < 0.5 ? texture2D(colors,uv) : texture2D(normals,uv);
        }
    `,new Uniforms().set('colors',new Uniform(target.textures[0])).set('normals',new Uniform(target.textures[1])));
    return {
        render(seconds:number) {
            if (!fitPerspective(canvas,view.camera,view.renderer)) return;
            const width = Math.max(1,Math.floor(canvas.width/2));
            target.setSize(width,canvas.height);
            view.camera.aspect = width/canvas.height;
            view.camera.updateProjectionMatrix();
            view.controls.update();
            mesh.rotation.y = seconds*0.25;
            view.renderer.setRenderTarget(target);
            view.renderer.render(view.scene,view.camera);
            view.renderer.setRenderTarget(null);
            view.renderer.render(pass.scene,pass.camera);
        },
        dispose() { diffuse.dispose(); geometry.dispose(); target.dispose(); view.controls.dispose(); view.renderer.dispose(); },
    };
}
