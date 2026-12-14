import {BufferGeometry, Color, ColorSpace, Fog, Points, PointsMaterial} from 'threekt';
import {Sphere, Vector3} from 'threekt/math';
import {GLBufferAttribute, GLBufferAttributeType} from 'threekt/render-gl';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 0, 2750], [0, 0, 0], 27, 5, 3500);
    view.controls.enabled = false;
    const background = Color.fromHex(0x050505);
    view.scene.background = background;
    view.scene.fog = new Fog(background, 2000, 3500);

    const particles = 300_000;
    const positions = new Float32Array(particles * 3);
    const alternate = new Float32Array(positions.length);
    const colors = new Uint8Array(positions.length);
    const color = new Color(0, 0, 0);
    for (let offset = 0; offset < positions.length; offset += 3) {
        const x = Math.random() - 0.5;
        const y = Math.random() - 0.5;
        const z = Math.random() - 0.5;
        positions.set([x * 1000, y * 1000, z * 1000], offset);
        alternate.set([z * 300, x * 300, y * 300], offset);
        color.setRGB(x + 0.5, y + 0.5, z + 0.5, ColorSpace.SRGB);
        colors.set([Math.round(color.r * 255), Math.round(color.g * 255), Math.round(color.b * 255)], offset);
    }

    const gl = canvas.getContext('webgl2')!;
    const buffers = [positions, alternate, colors].map(data => {
        const buffer = gl.createBuffer();
        gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
        gl.bufferData(gl.ARRAY_BUFFER, data, gl.STATIC_DRAW);
        return buffer;
    });
    const first = new GLBufferAttribute(buffers[0], GLBufferAttributeType.Float, 3, particles);
    const second = new GLBufferAttribute(buffers[1], GLBufferAttributeType.Float, 3, particles);
    const rgb = new GLBufferAttribute(buffers[2], GLBufferAttributeType.UnsignedByte, 3, particles, true);
    const geometry = new BufferGeometry().setAttribute('position', first).setAttribute('color', rgb);
    geometry.boundingSphere = new Sphere(new Vector3(), 500);
    const material = new PointsMaterial();
    material.size = 15;
    material.vertexColors = true;
    const points = new Points(geometry, material);
    view.scene.add(points);

    let drawCount = 10_000;
    return view.frame(seconds => {
        geometry.setAttribute('position', Math.floor(seconds / 2) % 2 === 0 ? first : second);
        drawCount = (Math.max(5000, drawCount) + Math.floor(500 * Math.random())) % particles;
        geometry.setDrawRange(0, drawCount);
        points.rotation.set(seconds * 0.1, seconds * 0.2, 0);
    }, () => {
        geometry.dispose();
        material.dispose();
        buffers.forEach(buffer => gl.deleteBuffer(buffer));
    });
}
