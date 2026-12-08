import {CompressedArrayTexture, Mesh, Uniform} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {loadSpiritedAway} from './loadSpiritedAway';
import {arraySliceMaterial} from './arraySliceMaterial';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const source = await loadSpiritedAway();
    const view = orbitExample(canvas, [0, 0, 7]);
    const texture = new CompressedArrayTexture(new Int8Array(source.layerSize * 3), source.width, source.height, 3);
    const panel = examplePanel(canvas);
    let from = 0, to = 0;
    function transfer(sourceLayer: number, destinationLayer: number) {
        view.renderer.copyCompressedTextureLayer(source, sourceLayer, texture, destinationLayer);
    }
    const geometry = new PlaneGeometry(1.9, 1);
    for (let i = 0; i < 3; i++) {
        const mesh = new Mesh(geometry, arraySliceMaterial(new Uniform(i), false, texture));
        mesh.position.x = (i - 1) * 2;
        mesh.rotation.x = Math.PI;
        view.scene.add(mesh);
        transfer(i, i);
    }
    addRange(panel, 'Source layer', 0, 5, from, value => { from = value; }, 1);
    addRange(panel, 'Destination layer', 0, 2, to, value => { to = value; }, 1);
    const button = document.createElement('button');
    button.textContent = 'Transfer layer';
    button.onclick = () => transfer(from, to);
    panel.append(button);
    return view.frame(undefined, () => { panel.remove(); source.dispose(); texture.dispose(); });
}
