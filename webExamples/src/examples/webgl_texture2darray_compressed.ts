import {Mesh, Uniform} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {arraySliceMaterial} from './arraySliceMaterial';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadSpiritedAway} from './loadSpiritedAway';
import {orbitExample} from './orbitExample';

export async function createExample(canvas:HTMLCanvasElement) {
    const texture = await loadSpiritedAway();
    const view = orbitExample(canvas,[0,0,70]);
    const layer = new Uniform(0);
    const mesh = new Mesh(new PlaneGeometry(50,25),arraySliceMaterial(layer,false,texture));
    mesh.rotation.x=Math.PI;
    view.scene.add(mesh);
    const panel = examplePanel(canvas);
    let animate = true;
    addToggle(panel,'Play frames',true,value=>{ animate=value; });
    addRange(panel,'Frame',0,texture.depth-1,0,value=>{ animate=false; layer.value=value; },1);
    return view.frame(seconds=>{ if (animate) layer.value=Math.floor(seconds*10)%texture.depth; },
        ()=>{ panel.remove(); texture.dispose(); mesh.geometry.dispose(); });
}
