import {Blending, Color, ColorSpace, CubeTexture, MeshBasicMaterial, Side} from 'threekt';
import {DDSLoader} from 'threekt/loaders-textures';
import {compressedTextureGallery} from './compressedTextureGallery';

const files = [
    'disturb_dxt1_nomip.dds', 'disturb_dxt1_mip.dds', 'hepatica_dxt3_mip.dds', 'explosion_dxt5_mip.dds',
    'disturb_argb_nomip.dds', 'disturb_argb_mip.dds', 'disturb_dx10_bc6h_signed_nomip.dds',
    'disturb_dx10_bc6h_signed_mip.dds', 'disturb_dx10_bc6h_unsigned_nomip.dds', 'disturb_dx10_bc6h_unsigned_mip.dds',
    'wave_normals_24bit_uncompressed.dds', 'Mountains.dds', 'Mountains_argb_mip.dds', 'Mountains_argb_nomip.dds',
];

export function createExample(canvas: HTMLCanvasElement) {
    const loader = new DDSLoader();
    return compressedTextureGallery(canvas, files, bytes => loader.parse(bytes), (texture, file) => {
        const material = new MeshBasicMaterial(Color.fromHex(0xffffff));
        if (texture instanceof CubeTexture) {
            for (const face of texture.images) face.colorSpace = ColorSpace.SRGB;
            material.envMap = texture;
        } else {
            if (!file.includes('bc6h') && !file.includes('normals')) texture.colorSpace = ColorSpace.SRGB;
            texture.anisotropy = 4;
            material.map = texture;
            if (file.startsWith('hepatica')) {
                material.alphaTest = 0.5;
                material.side = Side.Double;
            }
            if (file.startsWith('explosion')) {
                material.blending = Blending.Additive;
                material.transparent = true;
                material.depthTest = false;
                material.side = Side.Double;
            }
        }
        return material;
    });
}
