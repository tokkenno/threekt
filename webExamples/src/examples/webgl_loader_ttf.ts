import {Color, DirectionalLight, Fog, Group, Mesh, MeshBasicMaterial, MeshPhongMaterial} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import {TextGeometry} from 'threekt/loaders-fonts';
import fontUrl from './assets/fonts/ttf/kenpixel.ttf?url';
import {examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';
import {readExampleTrueType} from './readExampleTrueType';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(fontUrl);
    if (!response.ok) throw new Error('Unable to fetch KenPixel');
    const font = readExampleTrueType(await response.arrayBuffer());
    const view = orbitExample(canvas, [0, 400, 900], [0, 145, 0], 30, 1, 1500);
    view.scene.background = Color.fromHex(0);
    view.scene.fog = new Fog(Color.fromHex(0), 250, 1400);
    const white = new DirectionalLight(Color.fromHex(0xffffff), 0.4);
    white.position.set(0, 0, 1);
    view.scene.add(white);
    const colored = new DirectionalLight(new Color(0, 0, 0).setHSL(Math.random(), 1, 0.5), 2);
    colored.position.set(0, 30, 10);
    view.scene.add(colored);
    const material = new MeshPhongMaterial();
    material.flatShading = true;
    const mirror = new MeshBasicMaterial();
    mirror.opacity = 0.5;
    mirror.transparent = true;
    const floor = new Mesh(new PlaneGeometry(10000, 10000), mirror);
    floor.position.y = 100;
    floor.rotation.x = -Math.PI / 2;
    view.scene.add(floor);
    const group = new Group();
    group.position.y = 100;
    view.scene.add(group);
    const panel = examplePanel(canvas);
    const label = document.createElement('label');
    label.className = 'example-setting';
    const input = document.createElement('input');
    input.type = 'text';
    input.value = 'three.js';
    input.maxLength = 40;
    label.append('Text', input);
    panel.append(label);
    let geometry: TextGeometry | undefined;
    function refresh() {
        group.clear();
        geometry?.dispose();
        geometry = undefined;
        if (!input.value.trim()) return;
        geometry = new TextGeometry(input.value, Object.assign(new TextGeometry.Parameters(), {
            font, size: 70, depth: 20, curveSegments: 4, bevelEnabled: true, bevelThickness: 2, bevelSize: 1.5,
        }));
        geometry.computeBoundingBox();
        const bounds = geometry.boundingBox!;
        const x = -(bounds.min.x + bounds.max.x) / 2;
        const front = new Mesh(geometry, material);
        front.position.set(x, 30, 0);
        const reflection = new Mesh(geometry, material);
        reflection.position.set(x, -30, 20);
        reflection.rotation.x = Math.PI;
        group.add(front);
        group.add(reflection);
    }
    input.addEventListener('input', refresh);
    refresh();
    return view.frame(undefined, () => { panel.remove(); geometry?.dispose(); });
}
