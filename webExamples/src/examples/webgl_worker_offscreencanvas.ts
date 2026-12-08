import {examplePanel} from './exampleControls';
import {offscreenMatcapScene} from './offscreenMatcapScene';

export async function createExample(canvas: HTMLCanvasElement) {
    const view = await offscreenMatcapScene(canvas);
    const panel = examplePanel(canvas);
    const widthStyle = canvas.style.width;
    canvas.style.width = '50%';
    const workerCanvas = document.createElement('canvas');
    workerCanvas.style.cssText = 'position:absolute;top:0;left:50%;width:50%;height:100%;';
    canvas.after(workerCanvas);
    const offscreen = workerCanvas.transferControlToOffscreen();
    const worker = new Worker(new URL('./offscreenMatcapWorker.ts',import.meta.url),{type:'module'});
    let w = 0,h = 0,ratio = 1;
    worker.postMessage({canvas:offscreen,width:1,height:1,ratio},[offscreen]);
    const status = document.createElement('output');
    status.value = 'Main thread (left) · Worker (right)';
    const button = document.createElement('button');
    button.textContent = 'Start jank';
    panel.append(button,status);
    worker.onmessage = event => { status.value = String(event.data); };
    let workload: ReturnType<typeof setInterval> | undefined;
    button.onclick = () => {
        if (workload !== undefined) {
            clearInterval(workload);
            workload=undefined;
            button.textContent='Start jank';
        } else {
            button.textContent='Stop jank';
            workload=setInterval(()=>{
                const deadline=performance.now()+44;
                while (performance.now()<deadline) Math.sqrt(Math.random());
            },70);
        }
    };
    return {
        render() {
            const width=canvas.clientWidth,height=canvas.clientHeight,newRatio=devicePixelRatio;
            if (!width || !height) return;
            if (width!==w || height!==h || newRatio!==ratio) {
                w=width; h=height; ratio=newRatio;
                view.resize(w,h,ratio);
                worker.postMessage({width:w,height:h,ratio});
            }
            view.render(performance.now()/1000);
        },
        dispose() {
            clearInterval(workload);
            worker.terminate();
            workerCanvas.remove();
            canvas.style.width=widthStyle;
            panel.remove();
            view.dispose();
        },
    };
}
