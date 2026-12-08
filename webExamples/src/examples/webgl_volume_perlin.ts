import {perlinVolume} from './perlinVolume';

export function createExample(canvas: HTMLCanvasElement) {
    return perlinVolume(canvas, false);
}
