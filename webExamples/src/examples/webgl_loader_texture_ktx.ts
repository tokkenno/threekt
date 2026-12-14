import {Color, ColorSpace, MeshBasicMaterial, MeshStandardMaterial, Side} from 'threekt';
import {KTXLoader} from 'threekt/loaders-textures';
import {compressedTextureGallery} from './compressedTextureGallery';

const files = [
    'disturb_PVR2bpp.ktx', 'lensflare_PVR4bpp.ktx', 'disturb_BC1.ktx', 'lensflare_BC3.ktx',
    'normal.bc5.ktx', 'disturb_ETC1.ktx', 'normal.eac_rg.ktx', 'disturb_ASTC4x4.ktx', 'lensflare_ASTC8x8.ktx',
];

export function createExample(canvas: HTMLCanvasElement) {
    const loader = new KTXLoader();
    return compressedTextureGallery(canvas, files, bytes => loader.parse(bytes), (texture, file) => {
        if (file.startsWith('normal')) {
            const material = new MeshStandardMaterial(Color.fromHex(0xbcc5d6));
            material.normalMap = texture;
            return material;
        }
        texture.colorSpace = ColorSpace.SRGB;
        const material = new MeshBasicMaterial(Color.fromHex(0xffffff), texture);
        if (file.startsWith('lensflare')) {
            material.side = Side.Double;
            material.transparent = true;
            material.depthTest = false;
        }
        return material;
    });
}
