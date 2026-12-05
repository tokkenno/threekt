import {ImageTexture, type PerspectiveCamera, type Scene} from 'threekt';

export async function loadImageTexture(url: string): Promise<ImageTexture> {
    const image = new Image();
    image.src = url;
    await image.decode();
    return new ImageTexture(image);
}

export function followPointer(canvas: HTMLCanvasElement, camera: PerspectiveCamera, scene: Scene, verticalOffset = 0, minY = -Infinity, maxY = Infinity) {
    let x = 0;
    let y = 0;
    const move = (event: PointerEvent) => {
        if (!event.isPrimary) return;
        const bounds = canvas.getBoundingClientRect();
        x = event.clientX - bounds.left - bounds.width / 2;
        y = bounds.top + bounds.height / 2 - event.clientY;
    };
    const previousTouchAction = canvas.style.touchAction;
    canvas.style.touchAction = 'none';
    canvas.addEventListener('pointermove', move);
    return {
        update() {
            camera.position.x += (x - camera.position.x) * 0.05;
            const nextY = camera.position.y + (y + verticalOffset - camera.position.y) * 0.05;
            camera.position.y = Math.max(minY, Math.min(maxY, nextY));
            camera.lookAt(scene.position);
        },
        dispose() {
            canvas.removeEventListener('pointermove', move);
            canvas.style.touchAction = previousTouchAction;
        },
    };
}

export function examplePanel(canvas: HTMLCanvasElement): HTMLElement {
    const panel = document.createElement('section');
    panel.className = 'example-panel';
    canvas.after(panel);
    return panel;
}

export function addToggle(panel: HTMLElement, name: string, initial: boolean, update: (value: boolean) => void) {
    const label = document.createElement('label');
    label.className = 'example-setting';
    label.textContent = name;
    const input = document.createElement('input');
    input.type = 'checkbox';
    input.checked = initial;
    input.addEventListener('change', () => update(input.checked));
    label.append(input);
    panel.append(label);
    return input;
}

export function addSelect(panel: HTMLElement, name: string, options: Record<string, string>, initial: string, change: (value: string) => void) {
    const label = document.createElement('label');
    label.className = 'example-setting';
    label.textContent = name;
    const input = document.createElement('select');
    for (const [value, text] of Object.entries(options)) input.add(new Option(text, value));
    input.value = initial;
    input.addEventListener('change', () => change(input.value));
    label.append(input);
    panel.append(label);
}

export function addRange(panel: HTMLElement, name: string, min: number, max: number, initial: number,
                         update: (value: number) => void, step = 0.01) {
    const label = document.createElement('label');
    label.className = 'example-setting';
    const input = document.createElement('input');
    const output = document.createElement('output');
    input.type = 'range';
    input.min = String(min);
    input.max = String(max);
    input.step = String(step);
    input.value = String(initial);
    output.value = String(initial);
    input.addEventListener('input', () => {
        output.value = input.value;
        update(input.valueAsNumber);
    });
    label.append(name, output, input);
    panel.append(label);
}
