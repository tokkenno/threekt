import {loadGltf} from './loadGltf';
import {BoxGeometry, PlaneGeometry} from 'threekt/geometry';
import {
  BufferGeometry,
  Color,
  DirectionalLight,
  Float32BufferAttribute,
  Fog,
  HemisphereLight,
  LineBasicMaterial,
  LineSegments,
  Mesh,
  MeshBasicMaterial,
  MeshPhongMaterial,
  MeshStandardMaterial,
  PerspectiveCamera,
  Scene,
} from 'threekt';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {GridHelper} from 'threekt/helpers';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import model from './assets/BoomBox.glb?url';
import {AudioListener, PositionalAudio} from 'threekt/audio';
import {badCatSound, exampleAudio, loopingMediaElement} from './exampleAudio';
import {fitPerspective} from './fitPerspective';

async function loadBoomBox() {
    const gltf = await loadGltf(model);
    const material = new MeshPhongMaterial();
    material.map = (gltf.loadMaterial(0) as MeshStandardMaterial).map;
    return new Mesh(gltf.loadGeometry(0), material);
}

export async function createExample(canvas: HTMLCanvasElement) {
    const radio = await loadBoomBox();
    radio.geometry.rotateY(-Math.PI);
    radio.scale.setScalar(20);
    radio.position.y = 0.2;
    const scene = new Scene();
    const grey = Color.fromHex(0xa0a0a0);
    scene.background = grey;
    scene.fog = new Fog(grey, 2, 20);
    scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x8d8d8d), 3));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 3);
    sun.position.set(5, 5, 0);
    scene.add(sun);
    const floor = new Mesh(new PlaneGeometry(50, 50), new MeshPhongMaterial(Color.fromHex(0xcbcbcb)));
    floor.rotation.x = -Math.PI / 2;
    scene.add(floor);
    const grid = new GridHelper(50, 50, Color.fromHex(0xc1c1c1), Color.fromHex(0xc1c1c1));
    grid.position.y = 0.001;
    scene.add(grid);
    scene.add(radio);
    const red = new MeshBasicMaterial(Color.fromHex(0xff0000));
    red.transparent = true;
    red.opacity = 0.42;
    const wall = new Mesh(new BoxGeometry(2, 1, 0.1), red);
    wall.position.set(0, 0.5, -0.5);
    scene.add(wall);

    // Draw the inner hemisphere and outer cone in the horizontal plane around the emitter.
    const guides: number[] = [];
    for (const range of [Math.PI / 2, 230 * Math.PI / 360]) {
        const radius = range < 2 ? 0.72 : 1;
        const point = (direction: number) => [radius * Math.sin(direction), 0.05, radius * Math.cos(direction)];
        guides.push(0, 0.2, 0, ...point(-range), 0, 0.2, 0, ...point(range));
        for (let i = 0; i < 24; i++) guides.push(...point(range * (i / 12 - 1)), ...point(range * ((i + 1) / 12 - 1)));
    }
    scene.add(new LineSegments(new BufferGeometry().setAttribute('position', new Float32BufferAttribute(new Float32Array(guides), 3)),
        new LineBasicMaterial(Color.fromHex(0x1eaf61))));
    const camera = new PerspectiveCamera(45, 1, 0.1, 100);
    camera.position.set(3, 2, 3);
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.target.y = 0.1;
    controls.maxDistance = 7;
    let element: HTMLAudioElement | undefined;
    const audio = exampleAudio(canvas, async context => {
        const listener = new AudioListener();
        camera.add(listener);
        element = loopingMediaElement(badCatSound);
        await element.play();
        const positionalAudio = new PositionalAudio(listener);
        positionalAudio.setNodeSource(context.createMediaElementSource(element));
        positionalAudio.setRefDistance(1);
        positionalAudio.setDirectionalCone(180, 230, 0.1);
        radio.add(positionalAudio);
    });
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    return {
        render() {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            renderer.render(scene, camera);
        },
        dispose() { element?.pause(); audio.dispose(); controls.dispose(); renderer.dispose(); },
    };
}
