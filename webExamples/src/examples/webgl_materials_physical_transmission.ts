import {ImageTexture, Mesh, MeshPhysicalMaterial, Side, TextureFilter, Wrapping} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import panorama from './assets/hdr/royal_esplanade_2k.hdr.jpg?url';
import {addRange, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const environment = equirectangular(await loadImageTexture(panorama));
    const view = orbitExample(canvas, [0, 0, 120], [0, 0, 0], 40, 1, 2000);
    view.controls.minDistance = 10;
    view.controls.maxDistance = 150;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = environment;
    addHdrSky(view.scene, environment, 500);
    const stripes = document.createElement('canvas');
    stripes.width = stripes.height = 2;
    const context = stripes.getContext('2d')!;
    context.fillStyle = '#fff';
    context.fillRect(0, 1, 2, 1);
    const map = new ImageTexture(stripes);
    map.magFilter = TextureFilter.Nearest;
    map.wrapS = map.wrapT = Wrapping.Repeat;
    map.repeat.set(1, 3.5);
    const material = new MeshPhysicalMaterial();
    material.alphaMap = map;
    material.side = Side.Double;
    material.transparent = true;
    material.transmission = 1;
    material.roughness = 0;
    material.thickness = 0.01;
    view.scene.add(new Mesh(new SphereGeometry(20, 64, 32), material));
    const panel = examplePanel(canvas);
    const color = document.createElement('input');
    color.type = 'color'; color.value = '#ffffff'; color.setAttribute('aria-label', 'Color');
    color.addEventListener('input', () => material.color.setStyle(color.value));
    panel.append(color);
    for (const [field, label, min, max] of [
        ['transmission', 'Transmission', 0, 1], ['opacity', 'Opacity', 0, 1], ['metalness', 'Metalness', 0, 1],
        ['roughness', 'Roughness', 0, 1], ['ior', 'IOR', 1, 2], ['thickness', 'Thickness', 0, 5],
        ['specularIntensity', 'Specular intensity', 0, 1], ['envMapIntensity', 'Environment', 0, 1],
    ] as const) {
        addRange(panel, label, min, max, material[field], n => { material[field] = n; });
    }
    addRange(panel, 'Exposure', 0, 1, 1, n => { view.renderer.toneMappingExposure = n; });
    return view.frame(undefined, () => panel.remove());
}
