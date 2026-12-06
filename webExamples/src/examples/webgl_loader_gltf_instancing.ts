import {ToneMapping} from 'threekt/render-gl';
import documentUrl from './assets/damaged-helmet/glTF-instancing/DamagedHelmetGpuInstancing.gltf?url';
import palace from './assets/hdr/royal_esplanade_2k.hdr.jpg?url';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';
import {loadGltf} from './loadGltf';

const assets = import.meta.glob('./assets/damaged-helmet/{glTF,glTF-instancing}/*', { eager: true, query: '?url', import: 'default' }) as Record<string, string>;
export async function createExample(canvas: HTMLCanvasElement) {
    const resolve = (uri: string) => assets[uri.startsWith('../') ? `./assets/damaged-helmet/${uri.slice(3)}` : `./assets/damaged-helmet/glTF-instancing/${uri}`];
    const [gltf, sky] = await Promise.all([loadGltf(documentUrl, resolve), loadImageTexture(palace)]);
    const view = orbitExample(canvas, [-0.9, 0.41, -0.89], [0, 0.25, 0], 45, 0.25, 20);
    view.renderer.toneMapping = ToneMapping.Neutral;
    view.scene.environment = equirectangular(sky);
    addHdrSky(view.scene, sky, 15);
    view.scene.add(gltf.scene);
    return view.frame();
}
