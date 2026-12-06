import {loadGltf} from './loadGltf';
import {Color, CoreBox3, DirectionalLight, HemisphereLight, Mesh} from 'threekt';
import {Box3, Vector3} from 'threekt/math';
import horse from './assets/horse/Horse.glb?url';
import boomBox from './assets/BoomBox.glb?url';
import stork from './assets/gallery-gltf/Stork.glb?url';
import flamingo from './assets/gltf-physical/Flamingo.glb?url';
import parrot from './assets/gallery-gltf/Parrot.glb?url';
import dispersion from './assets/gltf-physical/DispersionTest.glb?url';
import {addSelect, examplePanel} from './exampleControls';
import {orbitExample} from './orbitExample';

export function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [3, 2, 3], [0, 0, 0], 45, 0.1, 100);
    view.camera.zoom = 2;
    view.camera.updateProjectionMatrix();
    view.scene.background = Color.fromHex(0x333333);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0x444444), 3));
    const sun = new DirectionalLight(Color.fromHex(0xffffff), 3);
    sun.position.set(2, 4, 3);
    view.scene.add(sun);
    const panel = examplePanel(canvas);
    const status = document.createElement('output');
    const files = [boomBox, stork, flamingo, parrot, dispersion];
    let request: AbortController | undefined;
    let current: Awaited<ReturnType<typeof loadGltf>> | undefined;
    function dispose(result: Awaited<ReturnType<typeof loadGltf>>) {
        result.scene.traverse(object => {
            if (object instanceof Mesh) {
                object.geometry.dispose();
                object.material.dispose();
            }
        });
    }
    function load(priority: RequestPriority) {
        request?.abort();
        const controller = new AbortController();
        request = controller;
        const { signal } = controller;
        const start = performance.now();
        let critical = 'loading', ready = 0, failed = 0;
        const update = () => {
            if (!signal.aborted) status.value = `Main asset (auto) ${critical} · Background (${priority}) ${ready}/${files.length}${failed ? ` · ${failed} failed` : ''}`;
        };
        update();
        for (const url of files) {
            loadGltf(url, undefined, { signal, priority, cache: 'reload' }).then(result => {
                dispose(result);
                ready++;
                update();
            }).catch(() => { failed++; update(); });
        }
        loadGltf(horse, undefined, { signal, priority: 'auto', cache: 'reload' }).then(result => {
            if (signal.aborted) { dispose(result); return; }
            if (current) { view.scene.remove(current.scene); dispose(current); }
            current = result;
            const box = CoreBox3.setFromObject(new Box3(), result.scene);
            const size = box.getSize(new Vector3());
            result.scene.scale.setScalar(2 / Math.max(size.x, size.y, size.z));
            result.scene.position.sub(CoreBox3.setFromObject(box, result.scene).getCenter(new Vector3()));
            view.scene.add(result.scene);
            critical = Math.round(performance.now() - start) + ' ms';
            update();
        }).catch(() => { critical = 'failed'; update(); });
    }
    addSelect(panel, 'Background priority', { low: 'Low', auto: 'Auto' }, 'low', value => load(value as RequestPriority));
    panel.append(status);
    load('low');
    return view.frame(undefined, () => {
        request?.abort();
        if (current) dispose(current);
        panel.remove();
    });
}
