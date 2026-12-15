import { AnimationClip, AnimationMixer, QuaternionKeyframeTrack, VectorKeyframeTrack } from 'threekt/animation';
import {
    Color, DirectionalLight, Group, HemisphereLight, InstancedMesh, Mesh, MeshBasicMaterial, MeshLambertMaterial,
    MeshNormalMaterial, MeshPhongMaterial, Object3D, Raycaster, Usage,
} from 'threekt';
import { BoxGeometry, CatmullRomCurve3, DodecahedronGeometry, SphereGeometry, TubeGeometry } from 'threekt/geometry';
import { Quaternion, Vector2, Vector3 } from 'threekt/math';
import { BenchmarkScene, type BenchmarkGraphics } from './scene';

/**
 * CPU-side engine work: a four-level hierarchy of 3 072 meshes whose world matrices change every frame,
 * keyframe animation of 64 groups through an `AnimationMixer`, 16 raycasts against the whole hierarchy per
 * frame, and a tube geometry generated again every 15 frames. Mirrors `SceneGraphBenchmark` in jvmExamples.
 */
export class SceneGraphBenchmark extends BenchmarkScene {
    private readonly root = new Group();
    private readonly branches: Group[] = [];
    private readonly twigs: Group[] = [];
    private mixer!: AnimationMixer;
    private readonly raycaster = new Raycaster();
    private readonly pointer = new Vector2();
    private markers!: InstancedMesh;
    private tube!: Mesh;
    private tubeFrame = -1;
    private previousTime = 0;
    private readonly dummy = new Object3D();
    private readonly target = new Vector3(0, 0, 0);

    constructor() { super('benchmark_scene_graph', 'Scene graph, animation and raycasting'); }

    setup(_graphics: BenchmarkGraphics) {
        const random = this.random;
        this.scene.background = Color.fromHex(0x1a1a22);
        this.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x333344), 2));
        const sun = new DirectionalLight(Color.fromHex(0xffffff), 1.5);
        sun.position.set(10, 20, 10);
        this.scene.add(sun);

        const leafGeometries = [new BoxGeometry(0.5, 0.5, 0.5), new DodecahedronGeometry(0.35, 0)];
        const leafMaterials = [new MeshNormalMaterial(), new MeshLambertMaterial(Color.fromHex(0x88aaff)), new MeshPhongMaterial(Color.fromHex(0xffaa66))];
        this.scene.add(this.root);
        const step = (index: number, count: number) => index / count * Math.PI * 2;
        for (let a = 0; a < 8; a++) {
            const branch = new Group();
            branch.position.set(Math.cos(step(a, 8)) * 14, 0, Math.sin(step(a, 8)) * 14);
            this.root.add(branch);
            this.branches.push(branch);
            for (let b = 0; b < 8; b++) {
                const twig = new Group();
                twig.position.set(Math.cos(step(b, 8)) * 5, random.range(-3, 3), Math.sin(step(b, 8)) * 5);
                branch.add(twig);
                this.twigs.push(twig);
                for (let c = 0; c < 8; c++) {
                    const node = new Group();
                    node.position.set(Math.cos(step(c, 8)) * 1.6, random.range(-0.5, 0.5), Math.sin(step(c, 8)) * 1.6);
                    twig.add(node);
                    for (let d = 0; d < 6; d++) {
                        const leaf = new Mesh(leafGeometries[d % 2], leafMaterials[(a + b + c + d) % 3]);
                        leaf.position.set(Math.cos(step(d, 6)) * 0.6, (d - 2.5) * 0.15, Math.sin(step(d, 6)) * 0.6);
                        node.add(leaf);
                    }
                }
            }
        }

        // Every twig plays the same two-second clip, each with its own phase.
        const axis = new Vector3(0, 1, 0);
        const q0 = new Quaternion().setFromAxisAngle(axis, 0);
        const q1 = new Quaternion().setFromAxisAngle(axis, Math.PI);
        const q2 = new Quaternion().setFromAxisAngle(axis, Math.PI * 2);
        const times = new Float64Array([0, 1, 2]);
        const clip = new AnimationClip('pulse', 2, [
            new VectorKeyframeTrack('.scale', times, new Float64Array([1, 1, 1, 1.4, 0.7, 1.4, 1, 1, 1])),
            new QuaternionKeyframeTrack('.quaternion', times, new Float64Array([
                q0.x, q0.y, q0.z, q0.w, q1.x, q1.y, q1.z, q1.w, q2.x, q2.y, q2.z, q2.w,
            ])),
        ]);
        this.mixer = new AnimationMixer(this.root);
        this.twigs.forEach((twig, i) => {
            const action = this.mixer.clipAction(clip, twig);
            action.time = i / 64 * 2;
            action.play();
        });

        this.markers = new InstancedMesh(new SphereGeometry(0.2, 8, 6), new MeshBasicMaterial(Color.fromHex(0xff3366)), 16);
        this.markers.instanceMatrix.setUsage(Usage.DynamicDraw);
        this.markers.frustumCulled = false;
        this.scene.add(this.markers);

        this.tube = new Mesh(createTube(0), new MeshPhongMaterial(Color.fromHex(0x66ffcc)));
        this.scene.add(this.tube);
    }

    update(time: number) {
        this.camera.position.set(Math.cos(time * 0.2) * 40, 22, Math.sin(time * 0.2) * 40);
        this.camera.lookAt(this.target);

        this.root.rotation.y = time * 0.1;
        this.branches.forEach((branch, i) => branch.rotation.set(0, time * 0.5 + i, Math.sin(time + i) * 0.2));
        this.mixer.update(time - this.previousTime);
        this.previousTime = time;

        // Hits are searched after the world matrices of this frame are known.
        this.scene.updateMatrixWorld();
        const dummy = this.dummy;
        for (let i = 0; i < 16; i++) {
            this.pointer.set((i % 4 - 1.5) / 2, (Math.floor(i / 4) - 1.5) / 2);
            this.raycaster.setFromCamera(this.pointer, this.camera);
            const hit = this.raycaster.intersectObject(this.root, true)[0];
            if (hit) {
                dummy.position.copyFrom(hit.point);
                dummy.scale.set(1, 1, 1);
            } else {
                dummy.scale.set(0, 0, 0);
            }
            dummy.updateMatrix();
            this.markers.setMatrixAt(i, dummy.matrix);
        }
        this.markers.instanceMatrix.markUpdated();

        const frame = Math.floor(Math.floor(time * 60 + 0.5) / 15);
        if (frame !== this.tubeFrame) {
            this.tubeFrame = frame;
            this.tube.geometry.dispose();
            this.tube.geometry = createTube(frame * 0.25);
        }
    }
}

function createTube(phase: number) {
    const points = Array.from({ length: 16 }, (_, i) => {
        const angle = i / 16 * Math.PI * 2;
        return new Vector3(Math.cos(angle) * 8, Math.sin(angle * 3 + phase) * 3, Math.sin(angle) * 8);
    });
    return new TubeGeometry(new CatmullRomCurve3(points, true), 400, 0.5, 16, true);
}
