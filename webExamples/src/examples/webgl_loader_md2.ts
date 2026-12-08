import {Color, Group, Mesh, MeshPhongMaterial} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import bodyUrl from './assets/gallery-2026-12/ratamahatta/ratamahatta.md2?url';
import {characterStage} from './characterStage';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {loadImageTexture} from './loadImageTexture';
import {loadMd2} from './loadMd2';

const models = import.meta.glob('./assets/gallery-2026-12/ratamahatta/*.md2', {query:'?url', import:'default', eager:true}) as Record<string,string>;
const images = import.meta.glob('./assets/gallery-2026-12/ratamahatta/skins/*.png', {query:'?url', import:'default', eager:true}) as Record<string,string>;
const base = './assets/gallery-2026-12/ratamahatta/';

export async function createExample(canvas: HTMLCanvasElement) {
    const [body, initial] = await Promise.all([loadMd2(bodyUrl), loadImageTexture(images[base+'skins/ratamahatta.png'])]);
    const view = characterStage(canvas, 4);
    const root = new Group();
    root.scale.setScalar(0.03);
    root.rotation.y = -Math.PI / 2;
    const bodyMaterial = Object.assign(new MeshPhongMaterial(Color.fromHex(0xffffff)), {map: initial});
    const mesh = new Mesh(body.geometry, bodyMaterial);
    mesh.frustumCulled = false;
    body.geometry.computeBoundingBox();
    root.position.y = -body.geometry.boundingBox!.min.y * root.scale.y;
    root.add(mesh);
    view.show(root);
    const mixer = new AnimationMixer(mesh);
    let active = mixer.clipAction(body.animations[0]).play();
    const panel = examplePanel(canvas);
    const status = document.createElement('output');
    const skins = Object.fromEntries(['ratamahatta','ctf_b','ctf_r','dead','gearwhore'].map(key => [key,key]));
    const weapons = Object.fromEntries(Object.keys(models).map(path => path.replace(base,'').replace('.md2',''))
        .filter(name => name !== 'ratamahatta').map(name => [name,name.replace(/^w_/,'')]));
    let weapon: {mesh: Mesh; mixer: AnimationMixer; play(name: string): void} | undefined;
    let activeName = body.animations[0].name, skinRequest = 0, weaponRequest = 0, wireframe = false, speed = 1;
    async function selectWeapon(name: string) {
        const request = ++weaponRequest;
        try {
            const [decoded, texture] = await Promise.all([loadMd2(models[base+name+'.md2']),
                loadImageTexture(images[base+'skins/'+name+'.png'])]);
            if (request !== weaponRequest) { decoded.geometry.dispose(); texture.dispose(); return; }
            if (weapon) { root.remove(weapon.mesh); weapon.mesh.geometry.dispose(); weapon.mesh.material.dispose(); }
            const material = Object.assign(new MeshPhongMaterial(Color.fromHex(0xffffff)), {map: texture});
            material.wireframe = wireframe;
            const mesh = new Mesh(decoded.geometry, material);
            mesh.frustumCulled = false;
            root.add(mesh);
            const player = new AnimationMixer(mesh);
            weapon = {mesh, mixer: player, play(next) {
                player.stopAllAction();
                const clip = decoded.animations.find(item => item.name === next);
                if (clip) player.clipAction(clip).reset().play();
            }};
            weapon.play(activeName);
            status.value = '';
        } catch { if (request === weaponRequest) status.value = 'Could not load weapon'; }
    }
    await selectWeapon('weapon');
    addSelect(panel,'Animation',Object.fromEntries(body.animations.map(clip=>[clip.name,clip.name])),activeName,name=>{
        active.stop();
        activeName = name;
        active = mixer.clipAction(body.animations.find(clip=>clip.name===name)!).reset().play();
        weapon?.play(name);
    });
    addSelect(panel,'Skin',skins,'ratamahatta',async name=>{
        const request = ++skinRequest;
        try {
            const texture = await loadImageTexture(images[base+'skins/'+name+'.png']);
            if (request !== skinRequest) { texture.dispose(); return; }
            bodyMaterial.map?.dispose();
            bodyMaterial.map = texture;
            status.value = '';
        } catch { if (request === skinRequest) status.value = 'Could not load skin'; }
    });
    addSelect(panel,'Weapon',weapons,'weapon',name=>{ void selectWeapon(name); });
    addToggle(panel,'Wireframe',false,value=>{
        wireframe = bodyMaterial.wireframe = value;
        if (weapon) weapon.mesh.material.wireframe = value;
    });
    addRange(panel,'Speed',0,2,speed,value=>{ speed=value; });
    panel.append(status);
    let previous: number | undefined;
    return view.frame(seconds=>{
        const delta = Math.min(0.1,seconds-(previous??seconds))*speed;
        previous=seconds;
        mixer.update(delta);
        weapon?.mixer.update(delta);
    },()=>{ skinRequest++; weaponRequest++; panel.remove(); });
}
