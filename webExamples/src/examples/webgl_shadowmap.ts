import {loadGltf} from './loadGltf';
import {
  AmbientLight,
  Color,
  DirectionalLight,
  Fog,
  Mesh,
  MeshPhongMaterial,
  MeshStandardMaterial,
  OrthographicCamera,
  Uniform,
  Uniforms
} from 'threekt';
import {AnimationMixer} from 'threekt/animation';
import {BoxGeometry, PlaneGeometry} from 'threekt/geometry';
import {FontLoader, TextGeometry} from 'threekt/loaders-fonts';
import {Vector4} from 'threekt/math';
import {ShadowMapType} from 'threekt/render-gl';
import horse from './assets/horse/Horse.glb?url';
import flamingo from './assets/gltf-physical/Flamingo.glb?url';
import stork from './assets/gallery-gltf/Stork.glb?url';
import parrot from './assets/gallery-gltf/Parrot.glb?url';
import fontUrl from './assets/fonts/helvetiker_bold.typeface.json?url';
import {addToggle, examplePanel} from './exampleControls';
import {fitPerspective} from './fitPerspective';
import {fullscreenPass} from './fullscreenPass';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const [font, models] = await Promise.all([
        fetch(fontUrl).then(response => response.text()).then(text => new FontLoader().parse(text)),
        Promise.all([horse, flamingo, stork, parrot].map(url => loadGltf(url))),
    ]);
    const { scene, camera, renderer, controls } = orbitExample(canvas, [700, 50, 2100], [0, -75, 25], 29, 1, 10000);
    camera.reversedDepth = true;
    const background = Color.fromHex(0x59472b);
    scene.background = background;
    scene.fog = new Fog(background, 1000, 10000);
    scene.add(new AmbientLight(Color.fromHex(0xffffff)));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 3);
    light.position.set(0, 1500, 1000);
    light.castShadow = true;
    light.shadow.bias = 0.0001;
    light.shadow.mapSize.setScalar(1024);
    const shadowCamera = light.shadow.camera as OrthographicCamera;
    shadowCamera.top = shadowCamera.right = 2000;
    shadowCamera.bottom = shadowCamera.left = -2000;
    shadowCamera.near = 1200;
    shadowCamera.far = 2500;
    scene.add(light);
    renderer.shadowMap.enabled = true;
    renderer.shadowMap.type = ShadowMapType.PCF;
    controls.enablePan = false;
    controls.maxPolarAngle = Math.PI / 2;
    controls.minDistance = 200;
    controls.maxDistance = 2800;

    const floor = -250;
    const sand = new MeshPhongMaterial(Color.fromHex(0xffdd99));
    const ground = new Mesh(new PlaneGeometry(10000, 10000), sand);
    ground.position.y = floor;
    ground.rotation.x = -Math.PI / 2;
    ground.receiveShadow = true;
    scene.add(ground);
    for (const [width, height, depth] of [[1500, 220, 150], [1600, 170, 250]]) {
        const base = new Mesh(new BoxGeometry(width, height, depth), sand);
        base.position.set(0, floor - 50, 20);
        base.castShadow = base.receiveShadow = true;
        scene.add(base);
    }
    const letters = new TextGeometry('THREE.JS', Object.assign(new TextGeometry.Parameters(), {
        font, size: 200, depth: 50, bevelEnabled: true, bevelSize: 5, bevelThickness: 2,
    }));
    letters.computeBoundingBox();
    const text = new Mesh(letters, new MeshPhongMaterial(Color.fromHex(0xff0000)));
    text.position.set(-(letters.boundingBox!.min.x + letters.boundingBox!.max.x) / 2, floor + 67, 0);
    text.castShadow = text.receiveShadow = true;
    scene.add(text);

    const mixer = new AnimationMixer(scene);
    const animals = models.flatMap((model, i) => {
        const geometry = model.loadGeometry(0);
        const lanes = [[300, 450, 600, -300, -450, -600], [40], [340], [700]][i];
        return lanes.map(z => {
            const material = new MeshStandardMaterial();
            material.vertexColors = true;
            const mesh = new Mesh(geometry, material);
            mesh.position.set(100 - Math.random() * 1000, floor + [0, 350, 350, 300][i], z);
            mesh.rotation.y = Math.PI / 2;
            mesh.castShadow = mesh.receiveShadow = true;
            scene.add(mesh);
            const clip = model.loadAnimation(0, () => mesh.uuid);
            mixer.clipAction(clip).setDuration(i === 3 ? 0.5 : 1).play();
            return { mesh, speed: [550, 500, 350, 450][i] };
        });
    });

    const bounds = new Vector4();
    const depth = new Uniform(null);
    const hud = fullscreenPass(`
        uniform sampler2D depthAtlas;
        uniform vec4 bounds;
        void main() {
            float depth = texture2D(depthAtlas, bounds.xy + vUv * bounds.zw).r;
            gl_FragColor = vec4(vec3(1.0 - depth), 1.0);
        }
    `, new Uniforms().set('depthAtlas', depth).set('bounds', new Uniform(bounds)));
    const panel = examplePanel(canvas);
    let showHUD = false;
    const toggle = addToggle(panel, 'Shadow map', false, value => { showHUD = value; });
    const onKey = (event: KeyboardEvent) => { if (event.code === 'KeyT' && !event.repeat) toggle.click(); };
    window.addEventListener('keydown', onKey);
    let previous: number | undefined;
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            const delta = Math.min(0.1, seconds - (previous ?? seconds));
            previous = seconds;
            mixer.update(delta);
            for (const { mesh, speed } of animals) {
                mesh.position.x += speed * delta;
                if (mesh.position.x > 1800) mesh.position.x = -1800;
            }
            controls.update();
            renderer.render(scene, camera);
            if (!showHUD) return;
            depth.value = renderer.shadowMap.getDepthView(light, bounds);
            if (!depth.value) return;
            const size = Math.floor(Math.min(canvas.clientWidth, canvas.clientHeight) / 3);
            renderer.autoClear = false;
            renderer.setViewport(10, canvas.clientHeight - size - 10, size, size);
            try { renderer.render(hud.scene, hud.camera); }
            finally { renderer.resetViewport(); renderer.autoClear = true; }
        },
        dispose() { window.removeEventListener('keydown', onKey); panel.remove(); controls.dispose(); renderer.dispose(); },
    };
}
