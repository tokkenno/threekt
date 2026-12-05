import {CubeCamera, LightProbe} from 'threekt';
import {SphericalHarmonics3, Vector3} from 'threekt/math';
import {RenderTargetType, WebGLRenderTarget} from 'threekt/render-gl';
import {loadExampleCubeMap} from './exampleCubeMap';
import {addEnvironment} from './exampleEnvironment';
import {addProbePreview} from './exampleLightProbe';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const faces = await loadExampleCubeMap('pisa');
    const view = orbitExample(canvas, [0, 0, 30], [0, 0, 0], 40, 1, 1000);
    view.controls.minDistance = 10;
    view.controls.maxDistance = 50;
    view.controls.enablePan = false;

    const size = 256;
    const target = new WebGLRenderTarget(size, size, RenderTargetType.Float);
    const camera = new CubeCamera(1, 1000);
    const background = addEnvironment(view.scene, faces, 100, true);
    const { renderer } = view;
    const harmonics = new SphericalHarmonics3();
    const coefficients = harmonics.coefficientArray;
    const basis = new Float64Array(9);
    const pixels = new Float32Array(size * size * 4);
    const ray = new Vector3();
    const color = new Vector3();
    let totalWeight = 0;
    try {
        renderer.setRenderTarget(target);
        camera.update((_face, faceCamera) => {
            renderer.render(view.scene, faceCamera);
            renderer.readRenderTargetPixels(target, 0, 0, size, size, pixels);
            for (let row = 0; row < size; row++) for (let column = 0; column < size; column++) {
                const x = 2 * (column + 0.5) / size - 1;
                const y = 2 * (row + 0.5) / size - 1;
                const lengthSq = 1 + x * x + y * y;
                const weight = 4 / (Math.sqrt(lengthSq) * lengthSq);
                const index = (row * size + column) * 4;
                color.set(pixels[index], pixels[index + 1], pixels[index + 2]);
                ray.set(x, y, 0).applyMatrix4(faceCamera.projectionMatrixInverse).transformDirection(faceCamera.matrixWorld);
                SphericalHarmonics3.getBasisAt(ray, basis);
                for (let band = 0; band < coefficients.length; band++) coefficients[band].addScaledVector(color, basis[band] * weight);
                totalWeight += weight;
            }
        });
    } finally {
        renderer.setRenderTarget(null);
        target.dispose();
    }
    view.scene.remove(background);
    addEnvironment(view.scene, faces, 100);
    const probe = new LightProbe(harmonics.scale(4 * Math.PI / totalWeight));
    view.scene.add(probe);
    addProbePreview(view.scene, probe, 5);
    return view.frame();
}
