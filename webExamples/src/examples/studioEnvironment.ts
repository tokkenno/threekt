import {Color, Mesh, MeshBasicMaterial, Scene, Side} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {PMREMGenerator, type WebGLRenderer} from 'threekt/render-gl';

// Position and size of the luminous panels in Three.js's RoomEnvironment.
export function studioEnvironment(renderer: WebGLRenderer) {
    const scene = new Scene();
    const geometry = new BoxGeometry();
    const interior = new MeshBasicMaterial(new Color(0.06, 0.06, 0.06));
    interior.side = Side.Back;
    const room = new Mesh(geometry, interior);
    room.position.set(-0.757, 9.719, 0.717);
    room.scale.set(31.713, 28.305, 28.591);
    scene.add(room);
    for (const [x, y, z, width, height, depth, intensity] of [
        [-16.116, 14.37, 8.208, 0.1, 2.428, 2.739, 50],
        [-16.109, 18.021, -8.207, 0.1, 2.425, 2.751, 50],
        [14.904, 12.198, -1.832, 0.15, 4.265, 6.331, 17],
        [-0.462, 8.89, 14.520, 4.38, 5.441, 0.088, 43],
        [3.235, 11.486, -12.541, 2.5, 2, 0.1, 20],
        [0, 20, 0, 1, 0.1, 1, 100],
    ]) {
        const panel = new Mesh(geometry, new MeshBasicMaterial(new Color(intensity, intensity, intensity)));
        panel.position.set(x, y - 3.5, z);
        panel.scale.set(width, height, depth);
        scene.add(panel);
    }
    const generator = new PMREMGenerator(renderer);
    const environment = generator.fromScene(scene, 128, undefined, 0.1, 100, 0.04);
    generator.dispose();
    return environment;
}
