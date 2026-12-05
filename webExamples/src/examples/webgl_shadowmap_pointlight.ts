import {
  AmbientLight,
  Color,
  ImageTexture,
  Mesh,
  MeshBasicMaterial,
  MeshPhongMaterial,
  PointLight,
  Side,
  TextureFilter,
  Wrapping
} from 'threekt';
import {BoxGeometry, SphereGeometry} from 'threekt/geometry';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 10, 40], [0, 10, 0], 45, 1, 1000);
    view.renderer.shadowMap.enabled = true;
    view.scene.add(new AmbientLight(Color.fromHex(0x111122), 3));
    const pixels = document.createElement('canvas');
    pixels.width = pixels.height = 2;
    const context = pixels.getContext('2d')!;
    context.fillStyle = '#fff';
    context.fillRect(0, 1, 2, 1);
    const stripes = new ImageTexture(pixels);
    stripes.magFilter = TextureFilter.Nearest;
    stripes.wrapS = stripes.wrapT = Wrapping.Repeat;
    stripes.repeat.set(1, 4.5);
    const shell = new MeshPhongMaterial();
    shell.side = Side.Double;
    shell.alphaMap = stripes;
    shell.alphaTest = 0.5;

    const lights = [0x0088ff, 0xff8888].map(hex => {
        const color = Color.fromHex(hex);
        const light = new PointLight(color, 200, 20);
        light.castShadow = true;
        light.shadow.bias = -0.005;
        light.shadow.mapSize.setScalar(128);
        light.shadow.radius = 10;
        light.add(new Mesh(new SphereGeometry(0.3, 12, 6), new MeshBasicMaterial(color.multiplyScalar(200))));
        const sphere = new Mesh(new SphereGeometry(2, 32, 8), shell);
        sphere.castShadow = sphere.receiveShadow = true;
        light.add(sphere);
        view.scene.add(light);
        return light;
    });
    const material = new MeshPhongMaterial(Color.fromHex(0xa0adaf));
    material.side = Side.Back;
    material.shininess = 10;
    material.specular.setHex(0x111111);
    const room = new Mesh(new BoxGeometry(30, 30, 30), material);
    room.position.y = 10;
    room.receiveShadow = true;
    view.scene.add(room);
    return view.frame(seconds => lights.forEach((light, index) => {
        const t = seconds + index * 10000;
        light.position.set(Math.sin(t * 0.6) * 9, Math.sin(t * 0.7) * 9 + 6, Math.sin(t * 0.8) * 9);
        light.rotation.set(t, 0, t);
    }));
}
