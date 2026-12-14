import {AmbientLight, Color, ColorSpace, DirectionalLight, Mesh, MeshPhongMaterial} from 'threekt';
import {TDSLoader} from 'threekt/loaders-3ds';
import gunUrl from './assets/portalgun/portalgun.3ds?url';
import normalUrl from './assets/portalgun/normal.jpg';
import colorUrl from './assets/portalgun/color.jpg';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [response, normal, color] = await Promise.all([
        fetch(gunUrl), loadImageTexture(normalUrl), loadImageTexture(colorUrl),
    ]);
    if (!response.ok) throw new Error('Could not load the 3DS portal gun.');
    color.colorSpace = ColorSpace.SRGB;
    const gun = new TDSLoader().parse(new Int8Array(await response.arrayBuffer()), name =>
        name.toLowerCase() === 'color.jpg' ? color : null);
    gun.traverse(object => {
        if (!(object instanceof Mesh)) return;
        for (const material of object.materials ?? [object.material]) {
            if (!(material instanceof MeshPhongMaterial)) continue;
            material.specular.set(0.1, 0.1, 0.1);
            material.normalMap = normal;
        }
    });
    const view = orbitExample(canvas, [0, 0, 2], [0, 0, 0], 60, 0.1, 10);
    view.controls.autoRotate = true;
    view.scene.background = Color.fromHex(0x24262c);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 3));
    const key = new DirectionalLight(Color.fromHex(0xffeedd), 3);
    key.position.set(0, 0, 2);
    view.scene.add(key);
    view.scene.add(gun);
    return view.frame(undefined, () => { normal.dispose(); color.dispose(); });
}
