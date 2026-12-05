import {BoxGeometry, PlaneGeometry} from 'threekt/geometry';
import {
  AmbientLight,
  BufferGeometry,
  Color,
  Float32BufferAttribute,
  LineBasicMaterial,
  LineSegments,
  Mesh,
  MeshPhongMaterial,
  SpotLight
} from 'threekt';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [4.6, 2.2, -2.1], [0, 0.5, 0], 35, 0.1, 100);
    view.controls.minDistance = 1;
    view.controls.maxDistance = 10;
    view.controls.maxPolarAngle = Math.PI / 2;
    view.renderer.shadowMap.enabled = true;
    const floor = new Mesh(new PlaneGeometry(100, 100), new MeshPhongMaterial(Color.fromHex(0x808080)));
    floor.rotation.x = -Math.PI / 2;
    floor.position.y = -0.05;
    floor.receiveShadow = true;
    const box = new Mesh(new BoxGeometry(0.3, 0.1, 0.2), new MeshPhongMaterial(Color.fromHex(0xaaaaaa)));
    box.position.y = 0.5;
    box.castShadow = box.receiveShadow = true;
    for (const object of [floor, box, new AmbientLight(Color.fromHex(0x444444))]) view.scene.add(object);

    const points = [0, 0, 0, 0, 0, 1];
    for (let i = 0; i < 32; i++) {
        const a = i * Math.PI / 16;
        const b = (i + 1) * Math.PI / 16;
        const x = Math.cos(a), y = Math.sin(a);
        points.push(x, y, 1, Math.cos(b), Math.sin(b), 1);
        if (i % 8 === 0) points.push(0, 0, 0, x, y, 1);
    }
    const cone = new BufferGeometry().setAttribute('position', new Float32BufferAttribute(new Float32Array(points), 3));
    const lights = [0xff7f00, 0x00ff7f, 0x7f00ff].map((hex, index) => {
        const color = Color.fromHex(hex);
        const light = new SpotLight(color, 10, 50, 0.3, 0.2);
        light.castShadow = true;
        const helper = new LineSegments(cone, new LineBasicMaterial(color));
        helper.frustumCulled = false;
        view.scene.add(light);
        view.scene.add(helper);
        const randomPosition = () => [Math.random() * 3 - 1.5, Math.random() + 1.5, Math.random() * 3 - 1.5, Math.random() * 0.7 + 0.1, Math.random()];
        let from = [1.5 * (1 - index), 4, index === 1 ? 3.5 : 4.5, 0.3, 0.2];
        let to = randomPosition();
        let sequence = 0;
        let duration = 2 + Math.random() * 3;
        return (seconds: number) => {
            const next = Math.floor(seconds / 5);
            if (next !== sequence) {
                sequence = next;
                from = to;
                to = randomPosition();
                duration = 2 + Math.random() * 3;
            }
            const t = 1 - (1 - Math.min(1, (seconds % 5) / duration)) ** 2;
            const [x, y, z, angle, penumbra] = from.map((value, i) => value + t * (to[i] - value));
            light.position.set(x, y, z);
            light.angle = angle;
            light.penumbra = penumbra;
            helper.position.copyFrom(light.position);
            const radius = light.distance * Math.tan(angle);
            helper.scale.set(radius, radius, light.distance);
            helper.lookAt(light.target.position);
        };
    });
    return view.frame(seconds => lights.forEach(update => update(seconds)));
}
