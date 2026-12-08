import parrot from './assets/gallery-gltf/Parrot.glb?url';
import {gpuFlockExample} from './gpuFlockExample';
import {loadGltf} from './loadGltf';

export async function createExample(canvas: HTMLCanvasElement) {
    const gltf = await loadGltf(parrot);
    return gpuFlockExample(canvas,gltf.loadGeometry(0));
}
