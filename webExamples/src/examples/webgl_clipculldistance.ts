import {BufferGeometry, Float32BufferAttribute, Mesh, Side, Uint8BufferAttribute, Uniform, Uniforms} from 'threekt';
import {ShaderMaterial} from 'threekt/render-gl';
import {examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas,[0,0,2],[0,0,0],50,1,10);
    const geometry = new BufferGeometry()
        .setAttribute('position',new Float32BufferAttribute(Float32Array.from({length:1800},()=>Math.random()-0.5),3))
        .setAttribute('rgba',new Uint8BufferAttribute(Int8Array.from({length:2400},()=>Math.random()*256),4,true));
    const time = new Uniform(0);
    const material = new ShaderMaterial(`
        uniform float time;
        attribute vec4 rgba;
        varying vec4 tint;
        varying float distanceToPlane;
        void main() {
            tint = rgba;
            distanceToPlane = (modelMatrix * vec4(position,1.0)).x - sin(time)*0.5;
            #ifdef USE_CLIP_DISTANCE
                gl_ClipDistance[0] = distanceToPlane;
            #endif
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position,1.0);
        }
    `, `
        uniform float hardwareClipping;
        varying float distanceToPlane;
        varying vec4 tint;
        void main() {
            if (hardwareClipping < 0.5 && distanceToPlane < 0.0) discard;
            gl_FragColor=tint;
        }
    `,new Uniforms().set('time',time).set('hardwareClipping',new Uniform(Number(view.renderer.capabilities.clipCullDistance))));
    material.clipCullDistance = true;
    material.side = Side.Double;
    material.transparent = true;
    const mesh = new Mesh(geometry,material);
    view.scene.add(mesh);
    const panel = examplePanel(canvas);
    panel.textContent = view.renderer.capabilities.clipCullDistance ? 'Hardware clip distance' : 'Fragment clipping fallback';
    return view.frame(seconds=>{ time.value=seconds; mesh.rotation.y=seconds*0.25; },()=>panel.remove());
}
