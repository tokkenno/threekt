import {Color, Mesh, MeshBasicMaterial, Side} from 'threekt';
import {BoxGeometry, TorusKnotGeometry} from 'threekt/geometry';
import {SimpleGI} from 'threekt/render-gl';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 0, 4], [0, 0, 0], 70, 0.1, 100);
    view.controls.minDistance = 1;
    view.controls.maxDistance = 10;
    const geometry = new TorusKnotGeometry(0.75, 0.3, 128, 32, 1);
    const material = new MeshBasicMaterial();
    material.vertexColors = true;
    const knot = new Mesh(geometry, material);
    view.scene.add(knot);

    const roomGeometry = new BoxGeometry(3, 3, 3);
    const walls = Array.from({length: 6}, () => {
        const wall = new MeshBasicMaterial(Color.fromHex(Math.floor(Math.random() * 0xffffff)));
        wall.side = Side.Back;
        return wall;
    });
    const room = new Mesh(roomGeometry, walls[0]);
    room.materials = walls;
    view.scene.add(room);

    const bake = new SimpleGI(view.renderer, view.scene, knot);
    return view.frame(() => { bake.update(); }, () => {
        bake.dispose();
        geometry.dispose();
        material.dispose();
        roomGeometry.dispose();
        walls.forEach(wall => wall.dispose());
    });
}
