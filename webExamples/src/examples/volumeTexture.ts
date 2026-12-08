// The gallery binds its array and volume samplers to their default texture unit.
export function volumeTexture(canvas: HTMLCanvasElement, width: number, height: number, depth: number,
                              data: Uint8Array | Float32Array, array = false) {
    const gl = canvas.getContext('webgl2')!;
    const target = array ? gl.TEXTURE_2D_ARRAY : gl.TEXTURE_3D;
    const texture = gl.createTexture();
    const format = gl.RED;
    const type = data instanceof Float32Array ? gl.FLOAT : gl.UNSIGNED_BYTE;
    const internal = type === gl.FLOAT ? gl.R32F : gl.R8;
    const filter = type === gl.FLOAT && !gl.getExtension('OES_texture_float_linear') ? gl.NEAREST : gl.LINEAR;
    function bind() {
        gl.activeTexture(gl.TEXTURE0);
        gl.bindTexture(target, texture);
    }
    bind();
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
    gl.texImage3D(target, 0, internal, width, height, depth, 0, format, type, data);
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 4);
    gl.texParameteri(target, gl.TEXTURE_MIN_FILTER, filter);
    gl.texParameteri(target, gl.TEXTURE_MAG_FILTER, filter);
    for (const axis of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T, gl.TEXTURE_WRAP_R]) {
        gl.texParameteri(target, axis, gl.CLAMP_TO_EDGE);
    }
    return { dispose() { gl.deleteTexture(texture); } };
}
