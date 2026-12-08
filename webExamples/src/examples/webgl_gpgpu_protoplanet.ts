import {BufferGeometry, Float32BufferAttribute, Points, Uniform, Uniforms} from 'threekt';
import {GPUComputationRenderer, ShaderMaterial} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import positionPass from './shaders/planet-position.frag.glsl?raw';
import velocityPass from './shaders/planet-velocity.frag.glsl?raw';
import vertex from './shaders/planet-particle.vert.glsl?raw';
import fragment from './shaders/planet-particle.frag.glsl?raw';

export function createExample(canvas: HTMLCanvasElement) {
    const width = 32;
    const view=orbitExample(canvas,[0,300,600],[0,0,0],75,1,15000);
    const simulator = new GPUComputationRenderer(width,width,view.renderer);
    const positionSeed=simulator.createTexture(), velocitySeed=simulator.createTexture();
    const uv = new Float32Array(width*width*2);
    for (let i=0;i<width*width;i++) {
        const angle=Math.random()*2*Math.PI;
        const radius=40+(Math.random()**0.65)*260;
        const x=Math.cos(angle),z=Math.sin(angle);
        positionSeed.data.set([x*radius,(Math.random()-0.5)*12,z*radius,1],i*4);
        velocitySeed.data.set([45*z,(Math.random()-0.5)*1.5,-45*x,1+Math.random()*40],i*4);
        uv.set([((i%width)+.5)/width,(Math.floor(i/width)+.5)/width],i*2);
    }
    const position=simulator.addVariable('texturePosition',positionPass,positionSeed);
    const velocity=simulator.addVariable('textureVelocity',velocityPass,velocitySeed);
    const gravity=new Uniform(100),density=new Uniform(0.45);
    velocity.material.uniforms.set('gravityConstant',gravity).set('density',density);
    simulator.setVariableDependencies(position,[position,velocity]);
    simulator.setVariableDependencies(velocity,[position,velocity]);
    simulator.init();
    const pos=new Uniform(null),vel=new Uniform(null),cameraConstant=new Uniform(1);
    const material=new ShaderMaterial(vertex,fragment,new Uniforms().set('texturePosition',pos).set('textureVelocity',vel)
        .set('density',density).set('cameraConstant',cameraConstant));
    const geometry=new BufferGeometry()
        .setAttribute('position',new Float32BufferAttribute(new Float32Array(width*width*3),3))
        .setAttribute('uv',new Float32BufferAttribute(uv,2));
    const points=new Points(geometry,material);
    points.frustumCulled=false;
    view.scene.add(points);
    const panel=examplePanel(canvas);
    addRange(panel,'Gravity',0,600,100,value=>{ gravity.value=value; },1);
    addRange(panel,'Density',0.15,2,0.45,value=>{ density.value=value; });
    return view.frame(()=>{
        simulator.compute();
        pos.value=simulator.getCurrentRenderTarget(position).texture;
        vel.value=simulator.getCurrentRenderTarget(velocity).texture;
        cameraConstant.value=canvas.height/Math.tan(view.camera.fov*Math.PI/360);
    },()=>{ panel.remove(); simulator.dispose(); geometry.dispose(); material.dispose(); });
}
