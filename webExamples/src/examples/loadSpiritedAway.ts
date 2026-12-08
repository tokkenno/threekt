import {CompressedArrayTexture} from 'threekt';
import frames from './assets/gallery-20/spiritedaway.etc2?url';

export async function loadSpiritedAway() {
    const response = await fetch(frames);
    if (!response.ok) throw new Error('Could not load the six texture array layers.');
    return new CompressedArrayTexture(new Int8Array(await response.arrayBuffer()), 496, 260, 6);
}
