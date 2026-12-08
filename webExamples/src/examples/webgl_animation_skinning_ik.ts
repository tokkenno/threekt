import {AmbientLight, Color, Mesh, MeshBasicMaterial, SkinnedMesh} from 'threekt';
import {CCDIKChain, CCDIKLink, CCDIKSolver} from 'threekt/animation';
import {SphereGeometry} from 'threekt/geometry';
import {Vector3} from 'threekt/math';
import kira from './assets/gallery-2026-12/kira.glb?url';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadGltf} from './loadGltf';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const {scene} = await loadGltf(kira);
    const model = scene.getObjectByName('Kira_Shirt_left') as SkinnedMesh;
    const bones = model.skeleton!.bones;
    const index = (name: string) => {
        const value = bones.findIndex(bone => bone.name === name);
        if (value === -1) throw new Error('Missing IK bone ' + name);
        return value;
    };
    const targetIndex = index('target_hand_l');
    const target = bones[targetIndex];
    const hand = bones[index('hand_l')];
    const sphere = scene.getObjectByName('boule');
    const head = scene.getObjectByName('head');
    scene.updateMatrixWorld(true);
    const focus = sphere?.getWorldPosition(new Vector3()) ?? target.getWorldPosition(new Vector3());
    if (sphere) hand.attach(sphere);
    scene.traverse(object => { if (object instanceof SkinnedMesh) object.frustumCulled = false; });
    const chain = new CCDIKChain(targetIndex, index('hand_l'), [
        new CCDIKLink(index('lowerarm_l'), new Vector3(1.2,-1.8,-0.4), new Vector3(1.7,-1.1,0.3)),
        new CCDIKLink(index('Upperarm_l'), new Vector3(0.1,-0.7,-1.8), new Vector3(1.1,0,-1.4)),
    ], 4);
    const solver = new CCDIKSolver(model, [chain]);
    const view = orbitExample(canvas, [0.973, 1.104, 0.732], [focus.x, focus.y, focus.z], 55, 0.01, 30);
    view.controls.minDistance = 0.2;
    view.controls.maxDistance = 2.5;
    view.controls.enableDamping = true;
    view.scene.background = Color.fromHex(0xf6f6f6);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 5));
    view.scene.add(scene);
    const marker = new Mesh(new SphereGeometry(0.025, 12, 8), new MeshBasicMaterial(Color.fromHex(0xd84453)));
    view.scene.add(marker);
    const panel = examplePanel(canvas);
    let enabled = true, step = false, follow = false, turnHead = false;
    addToggle(panel, 'Follow sphere', false, value => { follow = value; });
    addToggle(panel, 'Turn head towards sphere', false, value => { turnHead = value; });
    addToggle(panel, 'Update IK automatically', true, value => { enabled = value; });
    const button = document.createElement('button');
    button.textContent = 'Solve one step';
    button.onclick = () => { step = true; };
    panel.append(button);
    for (const [axis, label] of ['Target X','Target Y','Target Z'].entries()) {
        const initial = [target.position.x, target.position.y, target.position.z][axis];
        addRange(panel, label, initial - 0.35, initial + 0.35, initial, value => { target.position.setComponent(axis,value); }, 0.005);
    }
    return view.frame(() => {
        scene.updateMatrixWorld(true);
        if (enabled || step) solver.update();
        if (sphere && (follow || turnHead)) {
            sphere.getWorldPosition(focus);
            if (follow) view.controls.target.lerp(focus, 0.1);
            if (turnHead && head) {
                head.lookAt(focus);
                head.rotation.y += Math.PI;
            }
        }
        step = false;
        target.getWorldPosition(marker.position);
    }, () => panel.remove());
}
