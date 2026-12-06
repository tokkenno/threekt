import {Color, Mesh, MeshPhysicalMaterial} from 'threekt';
import {loadGltf} from './loadGltf';
import {ToneMapping} from 'threekt/render-gl';
import dragon from './assets/gltf-physical/DragonAttenuation.glb?url';
import palace from './assets/hdr/royal_esplanade_2k.hdr.jpg?url';
import {addRange, examplePanel} from './exampleControls';
import {equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [{ scene: model }, image] = await Promise.all([loadGltf(dragon), loadImageTexture(palace)]);
    const surfaces: MeshPhysicalMaterial[] = [];
    model.traverse(object => {
        if (object instanceof Mesh && object.material instanceof MeshPhysicalMaterial && object.material.transmission > 0) {
            surfaces.push(object.material);
        }
    });
    const surface = surfaces[0];
    const view = orbitExample(canvas, [-5, 0.5, 0], [0, 0.5, 0], 40, 1, 2000);
    view.controls.minDistance = 5;
    view.controls.maxDistance = 20;
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.renderer.setClearColor(Color.fromHex(0x000000), 0);
    view.scene.environment = equirectangular(image);
    view.scene.add(model);

    const previousBackground = canvas.style.background;
    canvas.style.background = 'linear-gradient(#888 0 25%, transparent 25% 80%, #888 80%), linear-gradient(to right, #f00 0 25%, #0f0 25% 50%, #00f 50% 75%, #000 75%)';

    const panel = examplePanel(canvas);
    for (const [label, tint] of [['Color', surface.color], ['Attenuation color', surface.attenuationColor], ['Specular color', surface.specularColor]] as const) {
        const field = document.createElement('label');
        field.className = 'example-setting';
        const picker = document.createElement('input');
        picker.type = 'color'; picker.value = `#${tint.getHexString()}`;
        picker.addEventListener('input', () => tint.setStyle(picker.value));
        field.append(label, picker);
        panel.append(field);
    }
    for (const [key, name, min, max] of [
        ['transmission', 'Transmission', 0, 1], ['opacity', 'Opacity', 0, 1], ['metalness', 'Metalness', 0, 1],
        ['roughness', 'Roughness', 0, 1], ['ior', 'IOR', 1, 2], ['thickness', 'Thickness', 0, 5],
        ['attenuationDistance', 'Attenuation distance', 0.01, 1], ['specularIntensity', 'Specular intensity', 0, 1],
        ['envMapIntensity', 'Environment', 0, 1],
    ] as const) {
        addRange(panel, name, min, max, surface[key], value => {
            surface[key] = value;
            if (key === 'opacity') surface.transparent = value < 1;
        });
    }
    addRange(panel, 'Exposure', 0, 1, 1, value => { view.renderer.toneMappingExposure = value; });
    return view.frame(undefined, () => { canvas.style.background = previousBackground; panel.remove(); });
}
