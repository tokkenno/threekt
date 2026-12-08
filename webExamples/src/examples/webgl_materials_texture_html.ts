import {Color, DirectionalLight, HemisphereLight, ImageTexture, Mesh, MeshStandardMaterial, Raycaster} from 'threekt';
import {BoxGeometry} from 'threekt/geometry';
import {Vector2} from 'threekt/math';
import fruit from './assets/758px-Canestra_di_frutta_(Caravaggio).jpg';
import {orbitExample} from './orbitExample';
import {examplePanel} from './exampleControls';
import {setPointer} from './raycastPointer';

export async function createExample(canvas: HTMLCanvasElement) {
    const response = await fetch(fruit);
    if (!response.ok) throw new Error('Could not load the inline image.');
    const blob = await response.blob();
    const inline = await new Promise<string>((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result));
        reader.onerror = reject;
        reader.readAsDataURL(blob);
    });
    const view = orbitExample(canvas, [2.4, 1.5, 4.7]);
    view.scene.background = Color.fromHex(0xaaaaaa);
    const drawing = document.createElement('canvas');
    drawing.width = drawing.height = 512;
    const ctx = drawing.getContext('2d')!;
    const texture = new ImageTexture(drawing);
    const material = new MeshStandardMaterial(Color.fromHex(0xffffff));
    material.map = texture;
    material.roughness = 0.38;
    const mesh = new Mesh(new BoxGeometry(2, 2, 2), material);
    view.scene.add(mesh);
    view.scene.add(new HemisphereLight(Color.fromHex(0xffffff), Color.fromHex(0xaaaaaa), 2.5));
    const light = new DirectionalLight(Color.fromHex(0xffffff), 1);
    light.position.set(1, 4, 3);
    view.scene.add(light);
    const panel = examplePanel(canvas);
    const field = document.createElement('input');
    field.placeholder = 'Type here…';
    field.setAttribute('aria-label', 'Text on the cube');
    const button = document.createElement('button');
    button.textContent = 'Click me';
    panel.append(field, button);
    let count = 0, revision = 0;
    const escape = (value: string) => value.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
    async function paint() {
        const request = ++revision;
        const html = `<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512">
          <foreignObject width="512" height="512"><div xmlns="http://www.w3.org/1999/xhtml"
            style="height:512px;box-sizing:border-box;padding:24px;text-align:center;background:#f8f6f0;color:#242629;font:26px sans-serif">
            Hello world!<br/>I’m <b>formatted</b> HTML 😀<br/><span dir="rtl">من فارسی صحبت میکنم</span>
            <div style="height:240px;display:flex;align-items:center;justify-content:center;gap:12px">
              <span style="writing-mode:vertical-rl">这是垂直文本</span>
              <img src="${inline}" width="180" style="transform:rotate(-8deg)"/>
              <svg xmlns="http://www.w3.org/2000/svg" width="64" height="64"><circle cx="32" cy="32" r="30" fill="#28785a"/>
                <text x="32" y="39" fill="white" text-anchor="middle" font-size="18">SVG</text></svg>
            </div>
            <div style="margin:0 auto;width:80%;height:42px;border:2px solid #888;border-radius:6px;overflow:hidden">${escape(field.value || 'Type here…')}</div>
            <div style="margin:10px auto;width:52%;height:43px;border-radius:6px;background:#27744e;color:white">${count ? 'Clicks: ' + count : 'Click me'}</div>
            </div></foreignObject></svg>`;
        const image = new Image();
        image.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(html);
        await image.decode();
        if (request === revision) { ctx.drawImage(image, 0, 0); texture.markUpdated(); }
    }
    await paint();
    field.oninput = () => { void paint(); };
    button.onclick = () => { count++; void paint(); };
    const raycaster = new Raycaster();
    const pointer = new Vector2();
    let down: [number, number] | undefined;
    function press(event: PointerEvent) { down = [event.clientX, event.clientY]; }
    function click(event: PointerEvent) {
        if (!down || Math.hypot(event.clientX - down[0], event.clientY - down[1]) > 5) return;
        setPointer(canvas, event, pointer);
        raycaster.setFromCamera(pointer, view.camera);
        const hit = raycaster.intersectObject(mesh)[0]?.uv;
        if (!hit || hit.x < 0.1 || hit.x > 0.9) return;
        if (hit.y > 0.24 && hit.y < 0.35) field.focus();
        if (hit.y > 0.13 && hit.y < 0.24 && hit.x > 0.24 && hit.x < 0.76) button.click();
    }
    canvas.addEventListener('pointerdown', press);
    canvas.addEventListener('pointerup', click);
    return view.frame(seconds => {
        if (document.activeElement !== field) mesh.rotation.y = seconds * 0.32;
    }, () => {
        revision++;
        canvas.removeEventListener('pointerdown', press);
        canvas.removeEventListener('pointerup', click);
        panel.remove();
        texture.dispose();
    });
}
