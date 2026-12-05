import {
  Color,
  DirectionalLight,
  Fog,
  HemisphereLight,
  Mesh,
  MeshLambertMaterial,
  MeshStandardMaterial,
  OrthographicCamera,
  Side,
  Uniform,
  Uniforms
} from 'threekt';
import {AnimationClip, AnimationMixer, VectorKeyframeTrack} from 'threekt/animation';
import {PlaneGeometry, SphereGeometry} from 'threekt/geometry';
import {ShaderMaterial} from 'threekt/render-gl';
import flamingo from './assets/gltf-physical/Flamingo.glb?url';
import {addRange, addToggle, examplePanel} from './exampleControls';
import {loadExampleGlb} from './exampleGlb';
import {encodeSrgb} from './fullscreenPass';
import {orbitExample} from './orbitExample';
import {type ExampleGltf, readExampleGltfGeometry} from './readExampleGltf';

type AnimatedFlamingo = ExampleGltf & { animations: { name: string; samplers: { input: number; output: number }[] }[] };

export async function createExample(canvas: HTMLCanvasElement) {
    const { json, buffer, start } = await loadExampleGlb<AnimatedFlamingo>(flamingo);
    const view = orbitExample(canvas, [0, 0, 250], [0, 0, 0], 30, 1, 5000);
    view.renderer.shadowMap.enabled = true;
    const white = Color.fromHex(0xffffff);
    view.scene.background = white;
    view.scene.fog = new Fog(white, 1, 5000);

    const hemi = new HemisphereLight(white, white, 2);
    hemi.color.setHSL(0.6, 1, 0.6);
    hemi.groundColor.setHSL(0.095, 1, 0.75);
    hemi.position.y = 50;
    view.scene.add(hemi);
    const sun = new DirectionalLight(white, 3);
    sun.color.setHSL(0.1, 1, 0.95);
    sun.position.set(-1, 1.75, 1).multiplyScalar(30);
    sun.castShadow = true;
    sun.shadow.mapSize.setScalar(2048);
    sun.shadow.bias = -0.0001;
    const shadowCamera = sun.shadow.camera as OrthographicCamera;
    shadowCamera.left = shadowCamera.bottom = -50;
    shadowCamera.right = shadowCamera.top = 50;
    shadowCamera.far = 3500;
    view.scene.add(sun);

    const groundColor = Color.fromHex(0xffffff).setHSL(0.095, 1, 0.75);
    const ground = new Mesh(new PlaneGeometry(10000, 10000), new MeshLambertMaterial(groundColor));
    ground.position.y = -33;
    ground.rotation.x = -Math.PI / 2;
    ground.receiveShadow = true;
    view.scene.add(ground);
    const sky = new ShaderMaterial(`
        varying vec3 vWorld;
        void main() {
            vWorld = (modelMatrix * vec4(position, 1.0)).xyz;
            gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        }
    `, `
        varying vec3 vWorld;
        uniform vec3 topColor;
        ${encodeSrgb}
        void main() {
            float h = normalize(vWorld + vec3(33.0)).y;
            gl_FragColor = vec4(encodeSrgb(mix(vec3(1.0), topColor, pow(max(h, 0.0), 0.6))), 1.0);
        }
    `, new Uniforms().set('topColor', new Uniform(hemi.color)));
    sky.side = Side.Back;
    sky.depthWrite = false;
    const dome = new Mesh(new SphereGeometry(4000, 32, 15), sky);
    dome.renderOrder = -1;
    view.scene.add(dome);

    const birdMaterial = new MeshStandardMaterial();
    birdMaterial.vertexColors = true;
    const bird = new Mesh(readExampleGltfGeometry(json, buffer, json.nodes[0].mesh, start), birdMaterial);
    bird.scale.setScalar(0.35);
    bird.position.y = 15;
    bird.rotation.y = -1;
    bird.castShadow = bird.receiveShadow = true;
    view.scene.add(bird);

    const values = (index: number) => {
        const accessor = json.accessors[index];
        const offset = start + (json.bufferViews[accessor.bufferView].byteOffset ?? 0) + (accessor.byteOffset ?? 0);
        return new Float64Array(new Float32Array(buffer, offset, accessor.count));
    };
    const animation = json.animations[0];
    const { input, output } = animation.samplers[0];
    const track = new VectorKeyframeTrack('.morphTargetInfluences', values(input), values(output));
    const mixer = new AnimationMixer(bird);
    mixer.clipAction(new AnimationClip(animation.name, -1, [track])).setDuration(1).play();

    const panel = examplePanel(canvas);
    addToggle(panel, 'Hemisphere light', true, enabled => { hemi.visible = enabled; });
    addToggle(panel, 'Directional light', true, enabled => { sun.visible = enabled; });
    addRange(panel, 'Shadow intensity', 0, 1, 1, value => { sun.shadow.intensity = value; });
    let previous = 0;
    return view.frame(seconds => { mixer.update(seconds - previous); previous = seconds; }, () => panel.remove());
}
