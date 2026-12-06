import {Color, Fog} from 'threekt';
import {GridHelper} from 'threekt/helpers';
import {ToneMapping} from 'threekt/render-gl';
import sky from './assets/hdr/venice_sunset_1k.hdr?url';
import {examplePanel} from './exampleControls';
import {exampleFerrari} from './exampleFerrari';
import {equirectangular, loadHdr} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ model, body, details, glass, wheels }, environment] = await Promise.all([
        exampleFerrari(0xff0000, 0.5, 0.03), loadHdr(sky),
    ]);
    const view = orbitExample(canvas, [4.25, 1.4, -4.5], [0, 0.5, 0], 40, 0.1, 100);
    view.controls.maxDistance = 9;
    view.controls.maxPolarAngle = Math.PI / 2;
    view.scene.background = Color.fromHex(0x333333);
    view.scene.fog = new Fog(Color.fromHex(0x333333), 10, 15);
    view.scene.environment = equirectangular(environment);
    view.scene.add(model);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.renderer.toneMappingExposure = 0.85;
    const grid = new GridHelper(20, 40, Color.fromHex(0xffffff), Color.fromHex(0xffffff));
    grid.material.opacity = 0.2;
    grid.material.depthWrite = false;
    grid.material.transparent = true;
    view.scene.add(grid);
    const panel = examplePanel(canvas);
    for (const [name, material, value] of [['Body', body, '#ff0000'], ['Details', details, '#ffffff'], ['Glass', glass, '#ffffff']] as const) {
        const label = document.createElement('label');
        label.className = 'example-setting';
        const input = document.createElement('input');
        input.type = 'color';
        input.value = value;
        input.addEventListener('input', () => material.color.setHex(parseInt(input.value.slice(1), 16)));
        label.append(name, input);
        panel.append(label);
    }
    return view.frame(seconds => {
        for (const wheel of wheels) wheel.rotation.x = -seconds * Math.PI * 2;
        grid.position.z = (-seconds * 4) % 0.5;
    }, () => panel.remove());
}
