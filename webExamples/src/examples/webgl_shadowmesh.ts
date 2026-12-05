import {
  AmbientLight,
  Color,
  DirectionalLight,
  Mesh,
  MeshBasicMaterial,
  MeshLambertMaterial,
  PointLight,
  Side
} from 'threekt';
import {BoxGeometry, CylinderGeometry, SphereGeometry, TorusGeometry} from 'threekt/geometry';
import {Matrix4} from 'threekt/math';
import {addToggle, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 2.5, 10], [0, 1, -2], 55, 1, 100);
    view.scene.background = Color.fromHex(0x0096ff);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 0.35));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 3);
    const bulb = new PointLight(Color.fromHex(0xffffff), 90);
    view.scene.add(sun);
    view.scene.add(bulb);
    const marker = new Mesh(new SphereGeometry(0.09), new MeshBasicMaterial());
    bulb.add(marker);
    const floor = new Mesh(new BoxGeometry(30, 0.01, 40), new MeshLambertMaterial(Color.fromHex(0x008200)));
    view.scene.add(floor);

    // Project the shadow geometry onto the ground plane using the homogeneous light position.
    const projection = new Matrix4();
    const shadowMaterial = new MeshBasicMaterial(Color.fromHex(0x003c00));
    shadowMaterial.side = Side.Double;
    const objects = [
        [new BoxGeometry(), 0xff0000, 0, 1, -1],
        [new CylinderGeometry(0.3, 0.3, 2), 0x0000ff, 0, 1, -2.5],
        [new TorusGeometry(1, 0.2, 10, 16), 0xff00ff, 0, 1, -6],
        [new SphereGeometry(0.5, 20, 10), 0xffffff, 4, 0.5, 2],
        [new CylinderGeometry(0, 0.5, 2, 4), 0xffff00, -4, 1, 2],
    ] as const;
    const pairs = objects.map(([geometry, hex, x, y, z]) => {
        const mesh = new Mesh(geometry, new MeshLambertMaterial(Color.fromHex(hex)));
        mesh.position.set(x, y, z);
        const shadow = new Mesh(geometry, shadowMaterial);
        shadow.matrixAutoUpdate = false;
        shadow.frustumCulled = false;
        view.scene.add(mesh);
        view.scene.add(shadow);
        return { mesh, shadow, y };
    });
    const panel = examplePanel(canvas);
    let point = false;
    addToggle(panel, 'Point light', false, value => { point = value; });
    return view.frame(seconds => {
        const x = Math.cos(seconds * 0.55) * 5, y = 7, z = Math.sin(seconds * 0.55) * 5;
        sun.position.set(x, y, z);
        bulb.position.copyFrom(sun.position);
        sun.visible = !point;
        bulb.visible = point;
        const w = point ? 1 : 0.001;
        const d = 0.01;
        projection.set(y - d * w, -x, 0, d * x,
                       0, -d * w, 0, d * y,
                       0, -z, y - d * w, d * z,
                       0, -w, 0, y);
        pairs.forEach(({ mesh, shadow, y }, index) => {
            if (index < 3) {
                mesh.position.y = y + 0.65 * (1 + Math.sin(seconds * 1.2 + index));
                mesh.rotation.set(seconds * 0.45, seconds * 0.65, 0);
            }
            mesh.updateMatrix();
            shadow.matrix.multiplyMatrices(projection, mesh.matrix);
            shadow.matrixWorldNeedsUpdate = true;
        });
    }, () => panel.remove());
}
