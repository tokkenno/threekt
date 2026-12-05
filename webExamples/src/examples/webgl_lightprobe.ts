import {
    Color,
    CubeTexture,
    DirectionalLight,
    Float32BufferAttribute,
    ImageTexture,
    LightProbe,
    Mesh,
    MeshBasicMaterial,
    MeshStandardMaterial,
    PerspectiveCamera,
    Scene,
} from 'threekt';
import {DomInputSurface, OrbitControls} from 'threekt/controls';
import {SphereGeometry} from 'threekt/geometry';
import {SphericalHarmonics3, Vector3} from 'threekt/math';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import {cubeFaces, loadExampleCubeMap} from './exampleCubeMap';
import {addEnvironment} from './exampleEnvironment';
import {fitPerspective} from './fitPerspective';

function probeFromCubeTexture(texture: CubeTexture) {
    const sh = new SphericalHarmonics3();
    const coefficients = sh.coefficientArray;
    const basis = new Float64Array(9);
    const coordinate = new Vector3();
    const direction = new Vector3();
    const color = new Color(0, 0, 0);
    const linear = new Vector3();
    const canvas = document.createElement('canvas');
    const context = canvas.getContext('2d', { willReadFrequently: true })!;
    let totalWeight = 0;

    // Project the texels onto the SH basis using their solid angles, as in LightProbeGenerator.
    // The face coordinates follow Threekt's cube sampling convention.
    texture.images.forEach((face, index) => {
        const image = face.image as HTMLImageElement;
        const size = image.naturalWidth;
        canvas.width = canvas.height = size;
        context.drawImage(image, 0, 0);
        const pixels = context.getImageData(0, 0, size, size).data;
        const step = 2 / size;
        for (let pixel = 0; pixel < size * size; pixel++) {
            const col = -1 + (pixel % size + 0.5) * step;
            const row = 1 - (Math.floor(pixel / size) + 0.5) * step;
            switch (index) {
                case 0: coordinate.set(1, row, -col); break;
                case 1: coordinate.set(-1, row, col); break;
                case 2: coordinate.set(col, 1, -row); break;
                case 3: coordinate.set(col, -1, row); break;
                case 4: coordinate.set(col, row, 1); break;
                case 5: coordinate.set(-col, row, -1); break;
            }
            const lengthSq = coordinate.lengthSq();
            const weight = 4 / (Math.sqrt(lengthSq) * lengthSq);
            totalWeight += weight;

            const offset = pixel * 4;
            color.setRGB(pixels[offset] / 255, pixels[offset + 1] / 255, pixels[offset + 2] / 255)
                .convertSRGBToLinear();
            linear.set(color.r, color.g, color.b);
            SphericalHarmonics3.getBasisAt(direction.copyFrom(coordinate).normalize(), basis);
            for (let band = 0; band < coefficients.length; band++) {
                coefficients[band].addScaledVector(linear, basis[band] * weight);
            }
        }
    });
    return new LightProbe(sh.scale(4 * Math.PI / totalWeight));
}

function addProbePreview(scene: Scene, probe: LightProbe) {
    const geometry = new SphereGeometry(1, 32, 16);
    const normals = geometry.getAttribute('normal') as Float32BufferAttribute;
    const colors = new Float32Array(normals.count * 3);
    const normal = new Vector3();
    const irradiance = new Vector3();
    for (let index = 0; index < normals.count; index++) {
        normal.set(normals.getX(index), normals.getY(index), normals.getZ(index));
        probe.sh.getIrradianceAt(normal, irradiance).multiplyScalar(1 / Math.PI);
        colors.set([irradiance.x, irradiance.y, irradiance.z], index * 3);
    }
    geometry.setAttribute('color', new Float32BufferAttribute(colors, 3));
    const material = new MeshBasicMaterial();
    material.vertexColors = true;
    const mesh = new Mesh(geometry, material);
    mesh.position.copyFrom(probe.position);
    scene.add(mesh);
    return material;
}

export async function createExample(canvas: HTMLCanvasElement) {
    const faces = await loadExampleCubeMap('pisa');
    const cube = new CubeTexture(cubeFaces.map(face => faces.get(face)!.value as ImageTexture));
    const scene = new Scene();
    addEnvironment(scene, faces, 100);

    const probe = probeFromCubeTexture(cube);
    probe.position.set(-10, 0, 0);
    scene.add(probe);
    const preview = addProbePreview(scene, probe);
    const directional = new DirectionalLight(Color.fromHex(0xffffff), 0.6);
    directional.position.set(10, 10, 10);
    scene.add(directional);

    const material = new MeshStandardMaterial();
    material.roughness = 0;
    material.envMap = cube;
    scene.add(new Mesh(new SphereGeometry(5, 64, 32), material));

    const camera = new PerspectiveCamera(40, 1, 1, 1000);
    camera.position.z = 30;
    const controls = new OrbitControls(camera, new DomInputSurface(canvas));
    controls.minDistance = 10;
    controls.maxDistance = 50;
    controls.enablePan = false;

    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const panel = document.createElement('aside');
    panel.className = 'example-panel';
    function addIntensity(name: string, value: number, update: (intensity: number) => void) {
        const label = document.createElement('label');
        label.className = 'example-setting';
        const title = document.createElement('span');
        title.textContent = name;
        const input = document.createElement('input');
        input.type = 'range';
        input.min = '0';
        input.max = '1';
        input.step = '0.02';
        input.valueAsNumber = value;
        const output = document.createElement('output');
        output.value = value.toFixed(2);
        input.addEventListener('input', () => {
            update(input.valueAsNumber);
            output.value = input.valueAsNumber.toFixed(2);
        });
        label.append(title, output, input);
        panel.append(label);
    }
    addIntensity('Light probe', probe.intensity, intensity => {
        probe.intensity = intensity;
        preview.color.setRGB(intensity, intensity, intensity);
    });
    addIntensity('Directional light', directional.intensity, intensity => { directional.intensity = intensity; });
    addIntensity('Environment map', material.envMapIntensity, intensity => { material.envMapIntensity = intensity; });
    canvas.parentElement?.append(panel);

    return {
        render() {
            if (!fitPerspective(canvas, camera, renderer)) return;
            controls.update();
            renderer.render(scene, camera);
        },
        dispose() {
            controls.dispose();
            renderer.dispose();
            panel.remove();
        },
    };
}
