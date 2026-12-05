import {
  AmbientLight,
  Color,
  CoreBox3,
  DirectionalLight,
  Group,
  Mesh,
  MeshPhongMaterial,
  PerspectiveCamera,
  Scene,
  Side,
} from 'threekt';
import {Box3, Vector3} from 'threekt/math';
import {
  AnimationClip,
  AnimationMixer,
  KeyframeTrack,
  QuaternionKeyframeTrack,
  VectorKeyframeTrack
} from 'threekt/animation';
import {DomInputSurface, OrbitControls} from 'threekt/controls';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import model from './assets/PrimaryIonDrive.glb?url';
import {exampleBloom} from './exampleBloom';
import {loadExampleGlb} from './exampleGlb';
import {fitPerspective} from './fitPerspective';
import {type ExampleGltf, readExampleGltfGeometry} from './readExampleGltf';

type IonDrive = ExampleGltf & {
    scenes: { nodes: number[] }[];
    scene: number;
    animations: { name?: string; channels: { sampler: number; target: { node: number; path: string } }[];
        samplers: { input: number; output: number; interpolation?: string }[] }[];
};

export async function createExample(canvas: HTMLCanvasElement) {
    const { json,buffer,start } = await loadExampleGlb<IonDrive>(model);
    const materials = json.materials.map((source,i) => {
        const [r,g,b,a] = source.pbrMetallicRoughness.baseColorFactor ?? [1,1,1,1];
        const material = new MeshPhongMaterial(new Color(r,g,b));
        material.side = source.doubleSided ? Side.Double : Side.Front;
        material.opacity = a;
        material.transparent = source.alphaMode === 'BLEND';
        material.depthWrite = !material.transparent;
        material.vertexColors = true;
        const [er,eg,eb] = source.emissiveFactor ?? [0,0,0];
        material.emissive.set(er,eg,eb).multiplyScalar(i===2 ? 5 : 2.5);
        return material;
    });
    const meshes = json.meshes.map((mesh,index) => mesh.primitives.map((primitive,id) => {
        const geometry = readExampleGltfGeometry(json,buffer,index,start,id);
        return { geometry, material: materials[primitive.material ?? 0] };
    }));
    const nodes = json.nodes.map(source => {
        const node = new Group();
        if (source.matrix) node.matrix.fromArray(Float64Array.from(source.matrix)).decompose(node.position,node.quaternion,node.scale);
        if (source.translation) node.position.set(...source.translation);
        if (source.rotation) node.quaternion.set(...source.rotation);
        if (source.scale) node.scale.set(...source.scale);
        if (source.mesh !== undefined) for (const {geometry,material} of meshes[source.mesh]) node.add(new Mesh(geometry,material));
        return node;
    });
    json.nodes.forEach((node,index) => {
        for (const child of node.children ?? []) nodes[index].add(nodes[child]);
    });
    const root = new Group();
    for (const index of json.scenes[json.scene ?? 0].nodes) root.add(nodes[index]);
    const box = CoreBox3.setFromObject(new Box3(), root);
    const center = box.getCenter(new Vector3());
    const size = box.getSize(new Vector3());
    const scale = 4.6 / Math.max(size.x,size.y,size.z);
    root.scale.setScalar(scale);
    root.position.copyFrom(center).multiplyScalar(-scale);
    const scene = new Scene();
    scene.add(root);
    scene.add(new AmbientLight(Color.fromHex(0xbbc5ef),0.9));
    const light = new DirectionalLight(Color.fromHex(0xffffff),2);
    light.position.set(-3,4,-2);
    scene.add(light);

    const read = (id:number,width:number) => {
        const acc = json.accessors[id], view = json.bufferViews[acc.bufferView];
        return new Float32Array(buffer,start+(view.byteOffset ?? 0)+(acc.byteOffset ?? 0),acc.count*width);
    };
    // The upstream example gets this clip from GLTFLoader, which has not been ported yet.
    const animation = json.animations[0];
    const tracks: KeyframeTrack[] = [];
    for (const { sampler, target } of animation.channels) {
        const { input, output } = animation.samplers[sampler];
        const node = nodes[target.node];
        const times = Float64Array.from(read(input, 1));
        if (target.path === 'rotation') {
            tracks.push(new QuaternionKeyframeTrack(`${node.uuid}.quaternion`, times, Float64Array.from(read(output, 4))));
        } else if (target.path === 'translation' || target.path === 'scale') {
            const property = target.path === 'translation' ? 'position' : 'scale';
            tracks.push(new VectorKeyframeTrack(`${node.uuid}.${property}`, times, Float64Array.from(read(output, 3))));
        }
    }
    const clip = new AnimationClip(animation.name ?? 'animation_0', -1, tracks);
    const mixer = new AnimationMixer(root);
    mixer.clipAction(clip.optimize()).play();

    const camera = new PerspectiveCamera(40,1,0.1,100);
    camera.position.set(-5,2.5,-4.5);
    const controls = new OrbitControls(camera,new DomInputSurface(canvas));
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const bloom = exampleBloom(canvas,renderer,false);
    let previous = 0;
    return {
        render(seconds:number) {
            if (!fitPerspective(canvas,camera,renderer)) return;
            controls.update();
            const delta = seconds - previous;
            previous = seconds;
            mixer.update(delta);
            bloom.render(scene,camera);
        },
        dispose() { bloom.dispose(); controls.dispose(); renderer.dispose(); },
    };
}
