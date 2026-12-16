import {
  BufferGeometry,
  Color,
  Float32BufferAttribute,
  HemisphereLight,
  LineBasicMaterial,
  LineSegments,
  Mesh,
  MeshLambertMaterial,
  PerspectiveCamera,
  Scene,
  SpotLight,
  TextureFilter,
} from 'threekt';
import {DomInputSurface} from 'threekt/input';
import {OrbitControls} from 'threekt/controls';
import {PlaneGeometry} from 'threekt/geometry';
import {CameraHelper} from 'threekt/helpers';
import {PLYLoader} from 'threekt/loaders-ply';
import {Vector3} from 'threekt/math';
import {ShadowMapType, ToneMapping, WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import lucyUrl from './assets/ply/Lucy100k.ply?url';
import disturbUrl from './assets/disturb.jpg?url';
import colorsUrl from './assets/colors.png?url';
import gridUrl from './assets/uv_grid_opengl.jpg?url';
import {fitPerspective} from './fitPerspective';
import {loadImageTexture} from './loadImageTexture';

function createCone() {
    const positions = [
        0, 0, 0, 0, 0, 1,
        0, 0, 0, 1, 0, 1,
        0, 0, 0, -1, 0, 1,
        0, 0, 0, 0, 1, 1,
        0, 0, 0, 0, -1, 1,
    ];
    for (let i = 0; i < 32; i++) {
        const start = i * Math.PI / 16;
        const end = (i + 1) * Math.PI / 16;
        positions.push(Math.cos(start), Math.sin(start), 1, Math.cos(end), Math.sin(end), 1);
    }
    const geometry = new BufferGeometry()
        .setAttribute('position', new Float32BufferAttribute(new Float32Array(positions), 3));
    const material = new LineBasicMaterial();
    material.fog = false
    material.toneMapped = false;
    return { cone: new LineSegments(geometry, material), material };
}

export async function createExample(canvas: HTMLCanvasElement) {
    const mapNames = ['disturb.jpg', 'colors.png', 'uv_grid_opengl.jpg'];
    const [response, textures] = await Promise.all([
        fetch(lucyUrl),
        Promise.all([disturbUrl, colorsUrl, gridUrl].map(loadImageTexture)),
    ]);
    if (!response.ok) throw new Error(`Could not load Lucy100k.ply (HTTP ${response.status}).`);
    for (const texture of textures) {
        texture.minFilter = TextureFilter.Linear;
        texture.magFilter = TextureFilter.Linear;
        texture.generateMipmaps = false;
    }

    const loader = new PLYLoader();
    const geometry = loader.parse(new Int8Array(await response.arrayBuffer()));
    geometry.scale(0.0024, 0.0024, 0.0024).computeVertexNormals();
    const lucy = new Mesh(geometry, new MeshLambertMaterial());
    lucy.rotation.y = -Math.PI / 2;
    lucy.position.y = 0.8;
    lucy.castShadow = true;
    lucy.receiveShadow = true;

    const floor = new Mesh(new PlaneGeometry(10, 10), new MeshLambertMaterial(Color.fromHex(0xbcbcbc)));
    floor.position.y = -1;
    floor.rotation.x = -Math.PI / 2;
    floor.receiveShadow = true;

    const light = new SpotLight(Color.fromHex(0xffffff), 100, 0, Math.PI / 6, 1);
    light.name = 'spotLight';
    light.map = textures[0];
    light.position.set(2.5, 5, 2.5);
    light.castShadow = true;
    light.shadow.mapSize.set(1024, 1024);
    const shadowCamera = light.shadow.camera as PerspectiveCamera;
    shadowCamera.near = 2;
    shadowCamera.far = 10;
    shadowCamera.updateProjectionMatrix();
    light.shadow.bias = -0.003;

    const { cone, material: coneMaterial } = createCone();
    const shadowHelper = new CameraHelper(shadowCamera);
    shadowHelper.frustumCulled = false;
    cone.frustumCulled = false;
    shadowHelper.visible = cone.visible = false;
    const scene = new Scene();
    scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x8d8d8d), 0.25));
    for (const object of [light, light.target, lucy, floor, cone, shadowHelper]) scene.add(object);

    const camera = new PerspectiveCamera(40, 1, 0.1, 100);
    camera.position.set(7, 4, 1);
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.minDistance = 2;
    controls.maxDistance = 10;
    controls.maxPolarAngle = Math.PI / 2;
    controls.target.set(0, 1, 0);
    controls.update();

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    renderer.toneMapping = ToneMapping.Neutral;
    renderer.toneMappingExposure = 1;
    renderer.shadowMap.enabled = true;
    renderer.shadowMap.type = ShadowMapType.PCF;

    const panel = document.createElement('aside');
    panel.className = 'example-panel';
    function addSetting(name: string, field: HTMLInputElement | HTMLSelectElement) {
        const label = document.createElement('label');
        label.className = 'example-setting';
        const title = document.createElement('span');
        title.textContent = name;
        label.append(title, field);
        panel.append(label);
        return label;
    }

    const maps = document.createElement('select');
    ['None', ...mapNames].forEach((name, index) => maps.add(new Option(name, String(index - 1))));
    maps.value = '0';
    maps.addEventListener('change', () => { light.map = textures[Number(maps.value)] ?? null; });
    addSetting('Map', maps);
    const color = document.createElement('input');
    color.type = 'color';
    color.value = '#ffffff';
    color.addEventListener('input', () => { light.color.setStyle(color.value); });
    addSetting('Color', color);

    function addRange(name: string, min: number, max: number, value: number, update: (value: number) => void) {
        const field = document.createElement('input');
        field.type = 'range';
        field.min = String(min);
        field.max = String(max);
        field.step = 'any';
        field.valueAsNumber = value;
        const output = document.createElement('output');
        output.value = value.toFixed(2);
        field.addEventListener('input', () => {
            update(field.valueAsNumber);
            output.value = field.valueAsNumber.toFixed(2);
        });
        addSetting(name, field).insertBefore(output, field);
    }
    addRange('Intensity', 0, 500, light.intensity, value => { light.intensity = value; });
    addRange('Distance', 0, 20, light.distance, value => { light.distance = value; });
    addRange('Angle', 0, Math.PI / 3, light.angle, value => { light.angle = value; });
    addRange('Penumbra', 0, 1, light.penumbra, value => { light.penumbra = value; });
    addRange('Decay', 1, 2, light.decay, value => { light.decay = value; });
    addRange('Focus', 0, 1, light.shadow.focus, value => { light.shadow.focus = value; });
    addRange('Shadow intensity', 0, 1, light.shadow.intensity, value => { light.shadow.intensity = value; });

    const helpers = document.createElement('input');
    helpers.type = 'checkbox';
    helpers.addEventListener('change', () => { shadowHelper.visible = cone.visible = helpers.checked; });
    addSetting('Helpers', helpers);
    canvas.parentElement?.append(panel);

    const target = new Vector3();
    return {
        render(seconds: number) {
            if (!fitPerspective(canvas, camera, renderer)) return;
            light.position.x = Math.cos(seconds / 3) * 2.5;
            light.position.z = Math.sin(seconds / 3) * 2.5;
            if (helpers.checked) {
                cone.position.copyFrom(light.position);
                const length = light.distance || 1000;
                const width = length * Math.tan(light.angle);
                cone.scale.set(width, width, length);
                cone.lookAt(target.setFromMatrixPosition(light.target.matrixWorld));
                coneMaterial.color.copyFrom(light.color);
            }
            controls.update();
            renderer.render(scene, camera);
            if (helpers.checked) shadowHelper.update();
        },
        dispose() {
            controls.dispose();
            renderer.dispose();
            panel.remove();
        },
    };
}
