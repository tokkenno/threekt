import {loadGltf} from './loadGltf';
import {Blending, Color, Mesh, MeshBasicMaterial, MeshPhysicalMaterial, MeshStandardMaterial} from 'threekt';
import {PlaneGeometry} from 'threekt/geometry';
import carUrl from './assets/gallery-gltf/ferrari.glb?url';
import shadowUrl from './assets/gallery-gltf/ferrari_ao.png';
import {loadImageTexture} from './loadImageTexture';

export async function exampleFerrari(paint: number, roughness: number, clearcoatRoughness: number) {
    const [{ scene: model }, map] = await Promise.all([loadGltf(carUrl), loadImageTexture(shadowUrl)]);
    const body = new MeshPhysicalMaterial(Color.fromHex(paint));
    body.metalness = body.clearcoat = 1;
    body.roughness = roughness;
    body.clearcoatRoughness = clearcoatRoughness;
    const details = new MeshStandardMaterial();
    details.metalness = 1;
    details.roughness = 0.5;
    const glass = new MeshPhysicalMaterial();
    glass.metalness = 0.25;
    glass.roughness = 0;
    glass.transmission = 1;
    for (const [names, material] of [
        [['body'], body],
        [['rim_fl', 'rim_fr', 'rim_rl', 'rim_rr', 'trim'], details],
        [['glass'], glass],
    ] as const) {
        for (const name of names) {
            model.getObjectByName(name)?.traverse(child => {
                if (child instanceof Mesh) child.material = material;
            });
        }
    }
    const shadowMaterial = new MeshBasicMaterial(Color.fromHex(0xffffff), map);
    shadowMaterial.blending = Blending.Multiply;
    shadowMaterial.transparent = true;
    shadowMaterial.premultipliedAlpha = true;
    shadowMaterial.toneMapped = false;
    shadowMaterial.depthWrite = false;
    const shadow = new Mesh(new PlaneGeometry(2.62, 5.2), shadowMaterial);
    shadow.rotation.x = -Math.PI / 2;
    shadow.position.y = 0.005;
    shadow.renderOrder = 2;
    model.add(shadow);
    const wheels = ['wheel_fl', 'wheel_fr', 'wheel_rl', 'wheel_rr'].map(name => model.getObjectByName(name)!);
    return { model, body, details, glass, wheels };
}
