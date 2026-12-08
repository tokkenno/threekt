import {Mesh, Uniform} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import source from './assets/gallery-20/spiritedaway.etc2?url';
import {arraySliceMaterial} from './arraySliceMaterial';
import {addRange, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(source);
    if (!response.ok) throw new Error('Could not load the six texture array layers.');
    const bytes = new Uint8Array(await response.arrayBuffer());
    const view = orbitExample(canvas, [0, 0, 7]);
    const gl = canvas.getContext('webgl2')!;
    const texture = gl.createTexture();
    const target = gl.TEXTURE_2D_ARRAY;
    const etc = gl.getExtension('WEBGL_compressed_texture_etc');
    if (!etc) throw new Error('ETC2 texture arrays are unavailable.');
    const format = etc.COMPRESSED_RGBA8_ETC2_EAC;
    const width = 496, height = 260;
    const stride = width * height;
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(target, texture);
    gl.compressedTexImage3D(target, 0, format, width, height, 3, 0, new Uint8Array(stride * 3));
    gl.texParameteri(target, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(target, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    const panel = examplePanel(canvas);
    let from = 0, to = 0;
    function transfer(sourceLayer: number, destinationLayer: number) {
        gl.activeTexture(gl.TEXTURE0);
        gl.bindTexture(target, texture);
        gl.compressedTexSubImage3D(target, 0, 0, 0, destinationLayer, width, height, 1, format,
            bytes.subarray(sourceLayer * stride, (sourceLayer + 1) * stride));
    }
    const geometry = new PlaneGeometry(1.9, 1);
    for (let i = 0; i < 3; i++) {
        const mesh = new Mesh(geometry, arraySliceMaterial(new Uniform(i), false));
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
    return view.frame(undefined, () => { panel.remove(); gl.deleteTexture(texture); });
}
