import {Color, Data3DTexture, Mesh, Side, TextureFilter, TextureFormat, Uniform, Uniforms} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import {ImprovedNoise} from './ImprovedNoise';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import vertex from './shaders/volume-cloud.vertex.glsl?raw';
import fragment from './shaders/volume-cloud.fragment.glsl?raw';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas,[0,0,1.8],[0,0,0],60);
    view.scene.background = Color.fromHex(0x0561a0);
    const size = 128, subsize = 29;
    const texture = new Data3DTexture(new Int8Array(size**3),size,size,size,TextureFormat.Red);
    texture.minFilter = texture.magFilter = TextureFilter.Linear;
    const threshold = new Uniform(0.25), frame = new Uniform(0);
    const uniforms = new Uniforms().set('map',new Uniform(texture)).set('cameraPos',new Uniform(view.camera.position))
        .set('base',new Uniform(Color.fromHex(0x798aa0))).set('opacity',new Uniform(0.25))
        .set('range',new Uniform(0.1)).set('steps',new Uniform(100)).set('frame',frame).set('threshold',threshold);
    const material = new RawShaderMaterial(vertex,fragment,uniforms);
    material.side = Side.Back;
    material.transparent = true;
    material.glslVersion = GLSLVersion.GLSL3;
    view.scene.add(new Mesh(new BoxGeometry(1,1,1),material));
    const noise = new ImprovedNoise();
    const panel = examplePanel(canvas);
    const status = document.createElement('output');
    panel.append(status);
    addRange(panel,'Threshold',0.01,0.8,0.25,value=>{ threshold.value=value; });
    let count = 0, next = 0;
    function addCloud() {
        const bytes = new Int8Array(subsize**3);
        const phase = count * 2.37;
        for (let z=0;z<subsize;z++) for (let y=0;y<subsize;y++) for (let x=0;x<subsize;x++) {
            const falloff = Math.max(0,1-Math.hypot(x/subsize-0.5,y/subsize-0.5,z/subsize-0.5)*1.5);
            bytes[x+subsize*(y+subsize*z)] = (128+128*noise.noise(x/9+phase,y/7,z/9))*falloff**2;
        }
        const source = new Data3DTexture(bytes,subsize,subsize,subsize,TextureFormat.Red);
        view.renderer.copyTextureToTexture3D(source,texture,count%4*31+4,Math.floor(count/4)%4*31+4,Math.floor(count/16)*31+4);
        status.value = ++count + ' / 64 uploaded regions';
    }
    const add = document.createElement('button');
    add.textContent='Upload next region';
    add.onclick=()=>{ if (count < 64) addCloud(); };
    panel.append(add);
    return view.frame(seconds=>{
        frame.value=Math.floor(seconds*60);
        if (count < 64 && seconds>=next) { addCloud(); next=seconds+1.5; }
    },()=>{ panel.remove(); texture.dispose(); });
}
