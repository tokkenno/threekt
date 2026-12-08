import {Color, Group, Mesh, MeshPhongMaterial} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import ogro from './assets/gallery-2026-12/ogro/ogro.md2?url';
import weapon from './assets/gallery-2026-12/ogro/weapon.md2?url';
import weaponSkin from './assets/gallery-2026-12/ogro/skins/weapon.jpg';
import {characterStage} from './characterStage';
import {examplePanel} from './exampleControls';
import {loadImageTexture} from './loadImageTexture';
import {loadMd2} from './loadMd2';

const skins = import.meta.glob('./assets/gallery-2026-12/ogro/skins/*', {query:'?url', import:'default', eager:true}) as Record<string,string>;
export async function createExample(canvas: HTMLCanvasElement) {
    const [body, equipment, gunMap, textures] = await Promise.all([loadMd2(ogro),loadMd2(weapon),loadImageTexture(weaponSkin),
        Promise.all(Object.entries(skins).filter(([path])=>!path.endsWith('weapon.jpg')).map(([,url])=>loadImageTexture(url)))]);
    const view = characterStage(canvas,16);
    const team = new Group();
    view.scene.add(team);
    const gunMaterial = Object.assign(new MeshPhongMaterial(Color.fromHex(0xffffff)), {map: gunMap});
    body.geometry.computeBoundingBox();
    const animations: {mixer: AnimationMixer; switchTo(name: string): void}[] = [];
    for (const [i, texture] of textures.entries()) {
        const root = new Group();
        root.position.set((i-(textures.length-1)/2)*1.1,-body.geometry.boundingBox!.min.y*0.022,0);
        root.scale.setScalar(0.022);
        root.rotation.y=-Math.PI/2;
        const mesh = new Mesh(body.geometry,Object.assign(new MeshPhongMaterial(Color.fromHex(0xffffff)), {map: texture}));
        const gun = new Mesh(equipment.geometry,gunMaterial);
        mesh.frustumCulled=gun.frustumCulled=false;
        root.add(mesh).add(gun);
        team.add(root);
        for (const [object, clips] of [[mesh,body.animations],[gun,equipment.animations]] as const) {
            const mixer = new AnimationMixer(object);
            const actions = Object.fromEntries(clips.map(clip=>[clip.name,mixer.clipAction(clip)]));
            let active = actions.stand.play();
            animations.push({mixer, switchTo(name:string) {
                const next = actions[name];
                if (next && next!==active) {
                    next.reset().setEffectiveWeight(1).play().crossFadeFrom(active,0.2);
                    active=next;
                }
            }});
        }
    }
    const panel = examplePanel(canvas);
    panel.textContent='Arrow keys to move and turn, Space to jump, Ctrl to crouch, A to attack.';
    const keys=new Set<string>();
    const events=new AbortController();
    window.addEventListener('keydown',event=>{
        if (!/^(Arrow|Space|Control|KeyA)/.test(event.code)) return;
        event.preventDefault();
        keys.add(event.code);
    },{signal:events.signal});
    window.addEventListener('keyup',event=>keys.delete(event.code),{signal:events.signal});
    window.addEventListener('blur',()=>keys.clear(),{signal:events.signal});
    let last: number | undefined;
    return view.frame(seconds=>{
        const delta=Math.min(0.075,seconds-(last??seconds));
        last=seconds;
        const advance=Number(keys.has('ArrowUp'))-Number(keys.has('ArrowDown'));
        const turn=Number(keys.has('ArrowLeft'))-Number(keys.has('ArrowRight'));
        const crouch=keys.has('ControlLeft')||keys.has('ControlRight');
        const action=keys.has('Space')?'jump':keys.has('KeyA')?(crouch?'crattack':'attack'):
            advance?(crouch?'cwalk':'run'):(crouch?'cstand':'stand');
        team.rotation.y+=turn*2.5*delta;
        const dx=Math.sin(team.rotation.y)*advance*delta*(crouch?2:4);
        const dz=Math.cos(team.rotation.y)*advance*delta*(crouch?2:4);
        team.position.x+=dx;
        team.position.z+=dz;
        view.camera.position.x+=dx;
        view.camera.position.z+=dz;
        view.controls.target.x+=dx;
        view.controls.target.z+=dz;
        for (const {mixer,switchTo} of animations) { switchTo(action); mixer.update(delta); }
    },()=>{ events.abort(); panel.remove(); });
}
