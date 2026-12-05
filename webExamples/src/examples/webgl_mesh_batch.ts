import {AmbientLight, BatchedMesh, Color, DirectionalLight, Group, Mesh, MeshPhongMaterial, Object3D} from 'threekt';
import {BoxGeometry, ConeGeometry, SphereGeometry} from 'threekt/geometry';
import {Vector4} from 'threekt/math';
import {addRange, addSelect, addToggle, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 0, 30], [0, 0, 0], 70, 1, 100);
    view.scene.background = Color.fromHex(0xffffff);
    view.scene.add(new AmbientLight(Color.fromHex(0xffffff), 0.6));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 2);
    sun.position.set(1, 1, 1);
    view.scene.add(sun);
    const geometries = [new ConeGeometry(1, 2), new BoxGeometry(2, 2, 2), new SphereGeometry(1, 16, 8)];
    function createInstance() {
        const transform = new Object3D();
        transform.position.set((Math.random() - 0.5) * 40, (Math.random() - 0.5) * 40, (Math.random() - 0.5) * 40);
        transform.scale.setScalar(0.5 + Math.random() * 0.5);
        transform.rotation.set(Math.random() * Math.PI * 2, Math.random() * Math.PI * 2, Math.random() * Math.PI * 2);
        transform.updateMatrix();
        return { transform, color: new Color(0, 0, 0).setHSL(Math.random() * 0.5, 0.6, 0.5),
            speed: Math.random() * 0.6, initialY: transform.rotation.y, alpha: Math.random() > 0.8 ? 0.5 : 1 };
    }
    const instances: ReturnType<typeof createInstance>[] = [];
    const maxCount = 20000;
    let count = 256, dynamic = 16, batched = true, transparent = true, sort = true, cull = true, customSort = true;
    let batch: BatchedMesh | undefined;
    let group: Group | undefined;
    const material = new MeshPhongMaterial();
    function disposeGroup() {
        if (batch) {
            view.scene.remove(batch);
            batch.dispose();
            batch = undefined;
        }
        if (group) {
            for (const object of group.children.asJsReadonlyArrayView()) (object as Mesh).material.dispose();
            view.scene.remove(group);
            group = undefined;
        }
    }
    function rebuild() {
        disposeGroup();
        while (instances.length < count) instances.push(createInstance());
        material.transparent = transparent;
        material.depthWrite = !transparent;
        if (batched) {
            batch = new BatchedMesh(count, 1536, 3072, material);
            batch.frustumCulled = false;
            batch.sortObjects = sort;
            batch.perObjectFrustumCulled = cull;
            if (customSort) batch.setCustomSort(items => items.sort((a, b) => transparent ? b.z - a.z : a.z - b.z));
            const ids = geometries.map(geometry => batch!.addGeometry(geometry));
            for (let i = 0; i < count; i++) {
                const { transform, color, alpha } = instances[i];
                const id = batch.addInstance(ids[i % ids.length]);
                batch.setMatrixAt(id, transform.matrix);
                batch.setColorAtVector4(id, new Vector4(color.r, color.g, color.b, transparent ? alpha : 1));
            }
            view.scene.add(batch);
        } else {
            group = new Group();
            for (let i = 0; i < count; i++) {
                const { transform, color, alpha } = instances[i];
                const surface = new MeshPhongMaterial(color);
                surface.transparent = transparent;
                surface.opacity = transparent ? alpha : 1;
                surface.depthWrite = !transparent;
                const mesh = new Mesh(geometries[i % geometries.length], surface);
                mesh.matrixAutoUpdate = false;
                mesh.matrix.copyFrom(transform.matrix);
                group.add(mesh);
            }
            view.scene.add(group);
        }
    }
    rebuild();
    const panel = examplePanel(canvas);
    addRange(panel, 'Count', 1, maxCount, count, value => { count = value; rebuild(); }, 1);
    addRange(panel, 'Dynamic', 0, maxCount, dynamic, value => { dynamic = value; }, 1);
    addSelect(panel, 'Method', { batched: 'Batched', regular: 'Regular' }, 'batched', value => { batched = value === 'batched'; rebuild(); });
    addToggle(panel, 'Transparent', transparent, value => { transparent = value; rebuild(); });
    addToggle(panel, 'Sort objects', sort, value => { sort = value; if (batch) batch.sortObjects = value; });
    addToggle(panel, 'Frustum culling per object', cull, value => { cull = value; if (batch) batch.perObjectFrustumCulled = value; });
    addToggle(panel, 'Use custom sort', customSort, value => { customSort = value; rebuild(); });
    return view.frame(seconds => {
        for (let i = 0; i < Math.min(count, dynamic); i++) {
            const { transform, speed, initialY } = instances[i];
            transform.rotation.y = initialY + seconds * speed;
            transform.updateMatrix();
            if (batch) batch.setMatrixAt(i, transform.matrix);
            if (group) {
                const mesh = group.children.asJsReadonlyArrayView()[i];
                mesh.matrix.copyFrom(transform.matrix);
                mesh.matrixWorldNeedsUpdate = true;
            }
        }
    }, () => { disposeGroup(); panel.remove(); });
}
