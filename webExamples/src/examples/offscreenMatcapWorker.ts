import {offscreenMatcapScene} from './offscreenMatcapScene';

let view: Awaited<ReturnType<typeof offscreenMatcapScene>> | undefined;
let width = 300, height = 150, ratio = 1;
function frame() {
    if (!view) return;
    view.render(performance.now()/1000);
    requestAnimationFrame(frame);
}

self.onmessage = async (event: MessageEvent<{canvas?: OffscreenCanvas; width:number; height:number; ratio:number}>) => {
    const request = event.data;
    ({width,height,ratio} = request);
    if (request.canvas) {
        try {
            view = await offscreenMatcapScene(request.canvas);
            frame();
        } catch (error) {
            self.postMessage(String(error));
        }
    }
    view?.resize(width,height,ratio);
};
