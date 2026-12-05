import {CubeTexture, Mesh, MeshBasicMaterial, TextureMapping} from 'threekt';
import {IcosahedronGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import {addSelect, addToggle, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import panorama from './assets/2294472375_24a3b8ef46_o.jpg?url';

const sources = import.meta.glob('./assets/cube/Bridge2/*.jpg', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;

export async function createExample(canvas: HTMLCanvasElement) {
    const faces = ['posx', 'negx', 'posy', 'negy', 'posz', 'negz'];
    const [images, image] = await Promise.all([
        Promise.all(faces.map(face => loadImageTexture(sources[`./assets/cube/Bridge2/${face}.jpg`]))),
        loadImageTexture(panorama),
    ]);
    const cube = new CubeTexture(images);
    const equi = equirectangular(image);
    const view = orbitExample(canvas, [0, 0, 3], [0, 0, 0], 70, 0.1, 100);
    view.controls.minDistance = 1.5;
    view.controls.maxDistance = 6;
    view.renderer.toneMapping = ToneMapping.Neutral;
    const skies = [addHdrSky(view.scene, cube, 50), addHdrSky(view.scene, equi, 50)];
    skies[1].visible = false;
    const material = new MeshBasicMaterial();
    material.envMap = cube;
    view.scene.add(new Mesh(new IcosahedronGeometry(1, 15), material));
    const panel = examplePanel(canvas);
    let refraction = false;
    function setMapping() {
        cube.mapping = refraction ? TextureMapping.CubeRefraction : TextureMapping.CubeReflection;
        equi.mapping = refraction ? TextureMapping.EquirectangularRefraction : TextureMapping.EquirectangularReflection;
    }
    addSelect(panel, 'Environment', { cube: 'Cube', equirectangular: 'Equirectangular' }, 'cube', value => {
        skies[0].visible = value === 'cube';
        skies[1].visible = !skies[0].visible;
        material.envMap = skies[0].visible ? cube : equi;
    });
    addToggle(panel, 'Refraction', false, value => { refraction = value; setMapping(); });
    const spin = [false, false, false];
    ['X', 'Y', 'Z'].forEach((axis, i) => addToggle(panel, `Rotate ${axis}`, false, value => { spin[i] = value; }));
    let sync = false;
    addToggle(panel, 'Sync material', false, value => { sync = value; });
    return view.frame(seconds => {
        const rotation = spin.map(enabled => enabled ? seconds * 0.4 : 0) as [number, number, number];
        for (const sky of skies) sky.rotation.set(...rotation);
        material.envMapRotation.set(sync ? rotation[0] : 0, sync ? rotation[1] : 0, sync ? rotation[2] : 0);
    }, () => panel.remove());
}
