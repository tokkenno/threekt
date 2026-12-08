import {BufferGeometry, Color, Float32BufferAttribute, InstancedMesh, Side, Uniform, Uniforms} from 'threekt';
import {Vector3} from 'threekt/math';
import {GPUComputationRenderer, ShaderMaterial} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import positionPass from './shaders/flock-position.frag.glsl?raw';
import velocityPass from './shaders/flock-velocity.frag.glsl?raw';

function triangles() {
    const positions = new Float32Array([
        0,0,-20, 0,4,-20, 0,0,30, 0,0,-15, -20,0,0, 0,0,15, 0,0,15, 20,0,0, 0,0,-15,
    ]).map(value=>value*0.2);
    const wings = new Float32Array(positions.length);
    wings[13] = wings[22] = 5;
    return new BufferGeometry()
        .setAttribute('position',new Float32BufferAttribute(positions,3))
        .setAttribute('wingOffset',new Float32BufferAttribute(wings,3));
}

export function gpuFlockExample(canvas: HTMLCanvasElement, model?: BufferGeometry) {
    const width = 32;
    const view = orbitExample(canvas,[0,100,480],[0,0,0],70,1,3000);
    view.scene.background = Color.fromHex(0xf1f1f1);
    const simulator = new GPUComputationRenderer(width,width,view.renderer);
    const initialPosition = simulator.createTexture();
    const initialVelocity = simulator.createTexture();
    for (let i=0;i<width*width;i++) {
        initialPosition.data.set([(Math.random()-0.5)*720,(Math.random()-0.5)*520,(Math.random()-0.5)*520,Math.random()*6.28],i*4);
        initialVelocity.data.set([(Math.random()-0.5)*10,(Math.random()-0.5)*10,(Math.random()-0.5)*10,1],i*4);
    }
    const position = simulator.addVariable('texturePosition',positionPass,initialPosition);
    const velocity = simulator.addVariable('textureVelocity','#define BOUNDS 800.0\n'+velocityPass,initialVelocity);
    const delta = new Uniform(0);
    const predator = new Vector3(100,100,0);
    const panel = examplePanel(canvas);
    position.material.uniforms.set('delta',delta);
    velocity.material.uniforms.set('delta',delta).set('predator',new Uniform(predator));
    for (const [label,name,value] of [
        ['Separation','separationDistance',20],['Alignment','alignmentDistance',20],['Cohesion','cohesionDistance',20],
    ] as const) {
        const uniform=new Uniform(value);
        velocity.material.uniforms.set(name,uniform);
        addRange(panel,label,1,100,value,next=>{ uniform.value=next; });
    }
    simulator.setVariableDependencies(position,[position,velocity]);
    simulator.setVariableDependencies(velocity,[position,velocity]);
    simulator.init();
    const outPosition = new Uniform(null), outVelocity = new Uniform(null);
    const geometry = model?.clone() ?? triangles();
    if (model) {
        const rest = geometry.getAttribute('position')!;
        const target = geometry.getMorphAttribute('position')?.[0];
        const displacement = new Float32Array(rest.count*3);
        if (target) {
            for (let i=0;i<rest.count;i++) {
                const rx = geometry.morphTargetsRelative ? 0 : rest.getX(i);
                const ry = geometry.morphTargetsRelative ? 0 : rest.getY(i);
                const rz = geometry.morphTargetsRelative ? 0 : rest.getZ(i);
                displacement.set([target.getX(i)-rx,target.getY(i)-ry,target.getZ(i)-rz],i*3);
            }
        }
        geometry.setAttribute('wingOffset',new Float32BufferAttribute(displacement,3));
    }
    const hasColor = geometry.hasAttribute('color');
    const material = new ShaderMaterial(`
        uniform sampler2D texturePosition, textureVelocity;
        attribute vec3 wingOffset;
        varying vec3 tint;
        void main() {
            int id = gl_InstanceID;
            vec2 reference = (vec2(float(id % ${width}),float(id / ${width})) + .5)/${width}.0;
            vec4 state = texture2D(texturePosition,reference);
            vec3 velocity = texture2D(textureVelocity,reference).xyz;
            vec3 forward = normalize(velocity + vec3(1e-5,0.0,0.0));
            vec3 right = normalize(cross(vec3(0,1,0),forward) + vec3(1e-5,0,0));
            vec3 up = cross(forward,right);
            float flap = ${model ? '(sin(state.w)*.5+.5)' : 'sin(state.w)'};
            vec3 vertexPosition = (position + wingOffset*flap)*${model ? '0.22' : '1.0'};
            vec3 transformed = mat3(right,up,forward)*vertexPosition + state.xyz;
            tint = ${hasColor ? 'color' : 'vec3(.18 + .3*fract(float(id)*.372))'};
            gl_Position = projectionMatrix * viewMatrix * vec4(transformed,1.0);
        }
    `,`
        varying vec3 tint;
        void main() { gl_FragColor=vec4(tint,1.0); }
    `,new Uniforms().set('texturePosition',outPosition).set('textureVelocity',outVelocity));
    material.vertexColors=hasColor;
    material.side=Side.Double;
    const flock = new InstancedMesh(geometry,material,width**2);
    flock.frustumCulled=false;
    view.scene.add(flock);
    if (model) addRange(panel,'Bird count',1,width**2,width**2,value=>{ flock.count=value; },1);
    function move(event:PointerEvent) {
        const rect=canvas.getBoundingClientRect();
        predator.set((event.clientX-rect.left)/rect.width-.5,.5-(event.clientY-rect.top)/rect.height,0);
    }
    function leave() { predator.set(100,100,0); }
    canvas.addEventListener('pointermove',move);
    canvas.addEventListener('pointerleave',leave);
    let previous: number | undefined;
    return view.frame(seconds=>{
        delta.value=Math.min(0.05,seconds-(previous??seconds-1/60));
        previous=seconds;
        simulator.compute();
        outPosition.value=simulator.getCurrentRenderTarget(position).texture;
        outVelocity.value=simulator.getCurrentRenderTarget(velocity).texture;
    },()=>{
        canvas.removeEventListener('pointermove',move);
        canvas.removeEventListener('pointerleave',leave);
        panel.remove();
        simulator.dispose();
        geometry.dispose();
        material.dispose();
    });
}
