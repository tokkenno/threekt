import {Float32DataTexture, Mesh, MeshStandardMaterial} from 'threekt';
import {TorusKnotGeometry} from 'threekt/geometry';
import {ToneMapping} from 'threekt/render-gl';
import sky2k from './assets/gallery-20/spruit_sunrise_2k.hdr.jpg';
import sky4k from './assets/gallery-20/spruit_sunrise_4k.hdr.jpg';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {addHdrSky, equirectangular} from './hdrEnvironments';
import {orbitExample} from './orbitExample';

async function readGainMap(url: string) {
    const response = await fetch(url);
    if (!response.ok) throw new Error('Could not load the Ultra HDR panorama.');
    const bytes = await response.arrayBuffer();
    const xmp = new TextDecoder().decode(bytes.slice(0, 65536));
    function tag(name: string, fallback = 0) {
        return Number(xmp.match(new RegExp(name + '="([^"]+)"'))?.[1] ?? fallback);
    }
    const length = tag('Item:Length');
    if (!length || length >= bytes.byteLength) throw new Error('Ultra HDR gain map is missing.');
    const start = bytes.byteLength - length;
    const [base, gain] = await Promise.all([bytes.slice(0, start), bytes.slice(start)].map(buffer =>
        createImageBitmap(new Blob([buffer], {type: 'image/jpeg'}), {colorSpaceConversion: 'none'})));
    const width = base.width, height = base.height;
    const canvas = new OffscreenCanvas(width, height);
    const ctx = canvas.getContext('2d', {willReadFrequently: true})!;
    ctx.drawImage(base, 0, 0);
    const sdr = ctx.getImageData(0, 0, width, height).data;
    ctx.drawImage(gain, 0, 0, width, height);
    const map = ctx.getImageData(0, 0, width, height).data;
    base.close();
    gain.close();
    const min = tag('hdrgm:GainMapMin'), max = tag('hdrgm:GainMapMax', 1);
    const gamma = tag('hdrgm:Gamma', 1);
    const offsetSDR = tag('hdrgm:OffsetSDR', 1 / 64), offsetHDR = tag('hdrgm:OffsetHDR', 1 / 64);
    const weight = Math.log2(Math.sqrt(1.8));
    const pixels = new Float32Array(sdr.length);
    for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
        const input = (y * width + x) * 4, output = ((height - 1 - y) * width + x) * 4;
        for (let c = 0; c < 3; c++) {
            const logGain = min + (max - min) * Math.pow(map[input + c] / 255, 1 / gamma);
            const hdr = Math.max(0, (sdr[input + c] / 255 + offsetSDR) * 2 ** (logGain * weight) - offsetHDR);
            pixels[output + c] = hdr <= 0.04045 ? hdr / 12.92 : ((hdr + 0.055) / 1.055) ** 2.4;
        }
        pixels[output + 3] = 1;
    }
    return new Float32DataTexture(pixels, width, height);
}

export async function createExample(canvas: HTMLCanvasElement) {
    let environment = await readGainMap(sky2k);
    const view = orbitExample(canvas, [0, 0, -6], [0, 0, 0], 50, 1, 100);
    view.renderer.toneMapping = ToneMapping.Neutral;
    let dome = addHdrSky(view.scene, environment, 40);
    view.scene.environment = equirectangular(environment);
    const material = new MeshStandardMaterial();
    material.metalness = 1;
    material.roughness = 0;
    const torus = new Mesh(new TorusKnotGeometry(1, 0.4, 128, 128, 1, 3), material);
    view.scene.add(torus);
    const panel = examplePanel(canvas);
    let rotating = true, last = 0, revision = 0;
    addToggle(panel, 'Auto rotate', true, value => { rotating = value; });
    addRange(panel, 'Metalness', 0, 1, 1, value => { material.metalness = value; });
    addRange(panel, 'Roughness', 0, 1, 0, value => { material.roughness = value; });
    addRange(panel, 'Exposure', 0, 4, 1, value => { view.renderer.toneMappingExposure = value; });
    const status = document.createElement('span');
    addSelect(panel, 'Resolution', {'2k': '2k', '4k': '4k'}, '2k', async value => {
        const request = ++revision;
        status.textContent = 'Loading panorama';
        try {
            const decoded = await readGainMap(value === '2k' ? sky2k : sky4k);
            if (request !== revision) { decoded.dispose(); return; }
            view.scene.remove(dome);
            dome.geometry.dispose();
            dome.material.dispose();
            environment.dispose();
            environment = decoded;
            view.scene.environment = equirectangular(environment);
            dome = addHdrSky(view.scene, environment, 40);
            status.textContent = '';
        } catch {
            if (request === revision) status.textContent = 'Could not load panorama';
        }
    });
    panel.append(status);
    return view.frame(seconds => {
        if (rotating) torus.rotation.y += Math.min(0.1, seconds - last) * 0.3;
        last = seconds;
    }, () => { revision++; panel.remove(); environment.dispose(); });
}
