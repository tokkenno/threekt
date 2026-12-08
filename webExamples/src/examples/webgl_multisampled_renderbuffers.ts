import {
  Color,
  Fog,
  Group,
  HemisphereLight,
  Mesh,
  MeshBasicMaterial,
  MeshLambertMaterial,
  Uniform,
  Uniforms
} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {WebGLRenderTarget} from 'threekt/render-gl';
import {addRange, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {fullscreenPass} from './fullscreenPass';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas,[0,0,600],[0,0,0],45,10,2000);
    view.scene.background = Color.fromHex(0xffffff);
    view.scene.fog = new Fog(Color.fromHex(0xcccccc),100,1500);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff),Color.fromHex(0x222222),5));
    const group = new Group();
    view.scene.add(group);
    const geometry = new SphereGeometry(10,32,20);
    const red = new MeshLambertMaterial(Color.fromHex(0xee0808));
    red.polygonOffset = true;
    red.polygonOffsetFactor = red.polygonOffsetUnits = 1;
    const white = new MeshBasicMaterial(Color.fromHex(0xffffff));
    white.wireframe = true;
    for (let i=0;i<50;i++) {
        const sphere = new Group();
        sphere.position.set(...Array.from({length:3},()=>Math.random()*600-300) as [number,number,number]);
        sphere.rotation.set(Math.random(),0,Math.random());
        sphere.scale.setScalar(Math.random()*5+5);
        sphere.add(new Mesh(geometry,red)).add(new Mesh(geometry,white));
        group.add(sphere);
    }
    const normal = new WebGLRenderTarget();
    const msaa = new WebGLRenderTarget(1,1,undefined,true,false,1,4);
    const divider = new Uniform(0.5);
    const pass = fullscreenPass(`
        uniform sampler2D withoutMSAA, withMSAA;
        uniform float divider;
        void main() {
            gl_FragColor = vUv.x < divider ? texture2D(withoutMSAA,vUv) : texture2D(withMSAA,vUv);
        }
    `,new Uniforms().set('withoutMSAA',new Uniform(normal.texture)).set('withMSAA',new Uniform(msaa.texture))
        .set('divider',divider));
    const panel = examplePanel(canvas);
    panel.append('Unfiltered | 4× MSAA');
    addRange(panel,'Comparison divider',0,1,0.5,value=>{ divider.value=value; });
    return {
        render(seconds:number) {
            if (!fitPerspective(canvas,view.camera,view.renderer)) return;
            view.controls.update();
            group.rotation.y = seconds*0.18;
            for (const target of [normal,msaa]) {
                target.setSize(canvas.width,canvas.height);
                view.renderer.setRenderTarget(target);
                view.renderer.render(view.scene,view.camera);
            }
            view.renderer.setRenderTarget(null);
            view.renderer.render(pass.scene,pass.camera);
        },
        dispose() { panel.remove(); normal.dispose(); msaa.dispose(); geometry.dispose(); view.controls.dispose(); view.renderer.dispose(); },
    };
}
