import {AmbientLight, Color, DirectionalLight, Fog, Mesh, MeshPhongMaterial, OrthographicCamera} from 'threekt';
import {BoxGeometry, PlaneGeometry, SphereGeometry} from 'threekt/geometry';
import {ShadowMapType} from 'threekt/render-gl';
import {addRange, addSelect, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [7,13,7], [0,0.5,0], 30, 1, 100);
    const background = Color.fromHex(0xcce0ff);
    view.scene.background = background;
    view.scene.fog = new Fog(background, 5, 100);
    view.scene.add(new AmbientLight(Color.fromHex(0xaaaaaa), 3));
    const light = new DirectionalLight(Color.fromHex(0xf0f6ff), 4.5);
    light.position.set(2, 8, 4);
    light.castShadow = true;
    light.shadow.mapSize.set(1024, 1024);
    const shadowCamera = light.shadow.camera as OrthographicCamera;
    shadowCamera.far = 20;
    shadowCamera.updateProjectionMatrix();
    light.shadow.radius = 24;
    light.shadow.bias = -0.0002;
    view.scene.add(light);
    view.renderer.shadowMap.enabled = true;
    view.renderer.shadowMap.type = ShadowMapType.PCSS;
    const groundMaterial = new MeshPhongMaterial(Color.fromHex(0x898989));
    const ground = new Mesh(new PlaneGeometry(200, 200, 8, 8), groundMaterial);
    ground.rotation.x = -Math.PI / 2;
    ground.receiveShadow = true;
    view.scene.add(ground);
    const column = new Mesh(new BoxGeometry(1,4,1), groundMaterial);
    column.position.y = 2;
    column.castShadow = column.receiveShadow = true;
    view.scene.add(column);
    const geometry = new SphereGeometry(0.3,20,20);
    const spheres = Array.from({length:20},()=>{
        const sphere = new Mesh(geometry,new MeshPhongMaterial(Color.fromHex(Math.random()*0xffffff|0)));
        sphere.position.set(Math.random()-0.5,0,Math.random()-0.5).normalize().multiplyScalar(1+Math.random()*2);
        sphere.castShadow = sphere.receiveShadow = true;
        view.scene.add(sphere);
        return {sphere,phase:Math.random()*Math.PI};
    });
    const panel = examplePanel(canvas);
    addSelect(panel,'Shadow filter',{PCSS:'PCSS',PCF:'PCF',Basic:'Hard shadows'},'PCSS',value=>{
        view.renderer.shadowMap.type = ShadowMapType.valueOf(value);
    });
    addRange(panel,'Light radius',1,48,light.shadow.radius,value=>{ light.shadow.radius=value; },1);
    return view.frame(seconds=>{
        for (const {sphere,phase} of spheres) sphere.position.y = 0.3 + Math.abs(Math.sin(seconds+phase))*4;
    },()=>panel.remove());
}
