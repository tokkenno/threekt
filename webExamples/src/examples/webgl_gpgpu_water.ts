import {Color, Mesh, Raycaster, Uniform, Uniforms} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {Vector2} from 'threekt/math';
import {GPUComputationRenderer, ShaderMaterial} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import {setPointer} from './raycastPointer';

export function createExample(canvas: HTMLCanvasElement) {
    const size = 128;
    const view = orbitExample(canvas,[1.7,1.4,1.7],[0,0,0],55,0.1,50);
    view.scene.background=Color.fromHex(0x282e36);
    const simulation = new GPUComputationRenderer(size,size,view.renderer);
    const seed=simulation.createTexture();
    for (let i=0;i<size*size;i++) {
        const x=i%size/size-.5,y=Math.floor(i/size)/size-.5;
        const z=0.012*Math.cos(70*Math.hypot(x,y))*Math.exp(-20*(x*x+y*y));
        seed.data.set([z,z,0,1],i*4);
    }
    const state=simulation.addVariable('heightmap',`
        uniform vec2 mousePos;
        uniform float mouseSize, viscosity, deep;
        void main() {
            vec2 cell = 1.0/resolution;
            vec2 uv = gl_FragCoord.xy*cell;
            vec4 value = texture2D(heightmap,uv);
            float neighbors = texture2D(heightmap,uv+vec2(cell.x,0)).r + texture2D(heightmap,uv-vec2(cell.x,0)).r
                + texture2D(heightmap,uv+vec2(0,cell.y)).r + texture2D(heightmap,uv-vec2(0,cell.y)).r;
            float next = (neighbors*.5-value.y)*viscosity;
            float phase = clamp(distance(uv,mousePos)*3.14159265359/mouseSize,0.0,3.14159265359);
            next -= (cos(phase)+1.0)*deep;
            gl_FragColor = vec4(next,value.x,0,1);
        }
    `,seed);
    simulation.setVariableDependencies(state,[state]);
    const mouse=new Vector2(-10,-10);
    const viscosity=new Uniform(.96),radius=new Uniform(.065),amplitude=new Uniform(.018);
    state.material.uniforms.set('mousePos',new Uniform(mouse)).set('viscosity',viscosity)
        .set('mouseSize',radius).set('deep',amplitude);
    simulation.init();
    const heights=new Uniform(null);
    const material=new ShaderMaterial(`
        uniform sampler2D heights;
        varying vec3 waveNormal;
        varying vec3 worldPosition;
        void main() {
            float z = texture2D(heights,uv).r;
            vec2 cell=vec2(1.0/${size}.0);
            float right = texture2D(heights,uv+vec2(cell.x,0)).r;
            float top = texture2D(heights,uv+vec2(0,cell.y)).r;
            vec4 world=modelMatrix*vec4(position.xy,z,1.0);
            waveNormal=normalize(mat3(modelMatrix)*vec3((z-right)*${size/2}.0,(z-top)*${size/2}.0,1.0));
            worldPosition=world.xyz;
            gl_Position=projectionMatrix*viewMatrix*world;
        }
    `,`
        varying vec3 waveNormal, worldPosition;
        void main() {
            vec3 normal=normalize(waveNormal);
            vec3 eye=normalize(cameraPosition-worldPosition);
            float fresnel=pow(1.0-max(0.0,dot(eye,normal)),3.0);
            float shine=pow(max(0.0,dot(reflect(-normalize(vec3(.4,.8,.25)),normal),eye)),24.0);
            vec3 color=mix(vec3(.02,.24,.46),vec3(.37,.65,.82),fresnel)+vec3(shine*.8);
            gl_FragColor=vec4(color,1.0);
        }
    `,new Uniforms().set('heights',heights));
    const surface=new Mesh(new PlaneGeometry(2,2,size-1,size-1),material);
    surface.rotation.x=-Math.PI/2;
    view.scene.add(surface);
    const raycaster=new Raycaster(), pointer=new Vector2();
    function stir(event:PointerEvent) {
        setPointer(canvas,event,pointer);
        raycaster.setFromCamera(pointer,view.camera);
        const hit=raycaster.intersectObject(surface)[0]?.uv;
        if (hit) mouse.set(hit.x,hit.y);
    }
    const panel=examplePanel(canvas);
    addRange(panel,'Ripple radius',.015,.15,.065,value=>{ radius.value=value; });
    addRange(panel,'Viscosity',.9,.999,.96,value=>{ viscosity.value=value; },.001);
    addRange(panel,'Ripple depth',.002,.08,.018,value=>{ amplitude.value=value; },.001);
    canvas.addEventListener('pointermove',stir);
    canvas.addEventListener('pointerdown',stir);
    return view.frame(()=>{
        simulation.compute();
        mouse.set(-10,-10);
        heights.value=simulation.getCurrentRenderTarget(state).texture;
    },()=>{
        canvas.removeEventListener('pointermove',stir);
        canvas.removeEventListener('pointerdown',stir);
        panel.remove();
        simulation.dispose();
        material.dispose();
        surface.geometry.dispose();
    });
}
