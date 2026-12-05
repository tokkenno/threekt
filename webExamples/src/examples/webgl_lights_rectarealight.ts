import {BoxGeometry, PlaneGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {
  Color,
  ImageTexture,
  Mesh,
  MeshBasicMaterial,
  MeshStandardMaterial,
  RectAreaLight,
  Side,
  TextureFilter,
  Wrapping
} from 'threekt';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 5, -15], [0, 5.5, 0], 45, 1);
    const checker = document.createElement('canvas');
    checker.width = checker.height = 2;
    const context = checker.getContext('2d')!;
    context.fillRect(0, 0, 2, 2);
    context.fillStyle = '#fff';
    context.fillRect(0, 0, 1, 1);
    context.fillRect(1, 1, 1, 1);
    const roughness = new ImageTexture(checker);
    roughness.wrapS = roughness.wrapT = Wrapping.Repeat;
    roughness.repeat.set(400, 400);
    roughness.magFilter = TextureFilter.Nearest;

    const floor = new MeshStandardMaterial(Color.fromHex(0x444444));
    floor.roughnessMap = roughness;
    view.scene.add(new Mesh(new BoxGeometry(2000, 0.1, 2000), floor));
    [0xff0000, 0x00ff00, 0x0000ff].forEach((hex, index) => {
        const color = Color.fromHex(hex);
        const light = new RectAreaLight(color, 5, 4, 10);
        light.position.set((index - 1) * 5, 6, 5);
        const panel = new MeshBasicMaterial(color);
        panel.side = Side.Back;
        light.add(new Mesh(new PlaneGeometry(light.width, light.height), panel));
        view.scene.add(light);
    });
    const material = new MeshStandardMaterial();
    material.roughness = 0;
    const knot = new Mesh(new TorusKnotGeometry(1.5, 0.5, 200, 16), material);
    knot.position.y = 5.5;
    view.scene.add(knot);
    return view.frame(seconds => { knot.rotation.y = seconds; });
}
