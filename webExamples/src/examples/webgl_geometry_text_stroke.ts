import {Color, Group, Mesh, MeshBasicMaterial, Side} from 'threekt';
import {ShapeGeometry} from 'threekt/geometry';
import {Font, FontLoader} from 'threekt/loaders-fonts';
import fontUrl from './assets/fonts/MPLUSRounded1c/MPLUSRounded1c-Regular.typeface.json?url';
import {orbitExample} from './orbitExample';
import {strokeGeometry} from './strokeGeometry';

export async function createExample(canvas: HTMLCanvasElement) {
    const font = new FontLoader().parse(await (await fetch(fontUrl)).text());
    const view = orbitExample(canvas, [0, -400, 1250], [0, -180, 0], 45, 1, 10000);
    view.scene.background = Color.fromHex(0xf0f0f0);
    const color = Color.fromHex(0x006699);
    const outline = new MeshBasicMaterial(color);
    outline.side = Side.Double;
    const fill = new MeshBasicMaterial(color);
    fill.side = Side.Double;
    fill.transparent = true;
    fill.opacity = 0.4;
    for (const [message, direction, x, y] of [
        ['   Three.js\nStroke text.', Font.Direction.Ltr, -100, 0],
        ['טקסט קו', Font.Direction.Rtl, -100, -300],
        ['文字描邊', Font.Direction.Tb, 300, -300],
    ] as const) {
        const shapes = font.generateShapes(message, 80, direction);
        const geometry = new ShapeGeometry(shapes);
        geometry.computeBoundingBox();
        const { min, max } = geometry.boundingBox!;
        const group = new Group();
        group.position.set(x - (min.x + max.x) / 2, y, 0);
        const text = new Mesh(geometry, fill);
        text.position.z = -150;
        group.add(text);
        for (const shape of shapes) {
            for (const contour of [shape, ...shape.holes.asJsReadonlyArrayView()]) {
                group.add(new Mesh(strokeGeometry(contour.getPoints().asJsReadonlyArrayView(), 5, true), outline));
            }
        }
        view.scene.add(group);
    }
    return view.frame();
}
