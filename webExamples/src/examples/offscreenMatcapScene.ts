import {Color, Fog, Group, ImageTexture, Mesh, MeshMatcapMaterial, PerspectiveCamera, Scene} from 'threekt';
import {IcosahedronGeometry} from 'threekt/geometry';
import {WebGL2Context, WebGLRenderer} from 'threekt/render-gl';
import matcapUrl from './assets/gallery-2026-12/matcap-porcelain-white.jpg';

export async function offscreenMatcapScene(canvas: HTMLCanvasElement | OffscreenCanvas) {
    const response = await fetch(matcapUrl);
    const texture = new ImageTexture(await createImageBitmap(await response.blob(),{imageOrientation:'flipY'}));
    const renderer = new WebGLRenderer(new WebGL2Context(canvas));
    const camera = new PerspectiveCamera(40,1,1,1000);
    camera.position.z = 200;
    const color = Color.fromHex(0x444466);
    const scene = new Scene();
    scene.background = color;
    scene.fog = new Fog(color,100,400);
    const group = new Group();
    scene.add(group);
    const geometry = new IcosahedronGeometry(5,8);
    const materials = [0xaa24df,0x605d90,0xe04a3f,0xe30456].map(hex => {
        const material = new MeshMatcapMaterial();
        material.color.setHex(hex);
        material.matcap = texture;
        return material;
    });
    let seed = 1;
    function random() {
        const value = Math.sin(seed++) * 10000;
        return value-Math.floor(value);
    }
    for (let i=0;i<100;i++) {
        const mesh = new Mesh(geometry,materials[i%materials.length]);
        mesh.position.set(random()*200-100,random()*200-100,random()*200-100);
        mesh.scale.setScalar(random()+1);
        group.add(mesh);
    }
    return {
        resize(width:number,height:number,ratio:number) {
            camera.aspect=width/height;
            camera.updateProjectionMatrix();
            renderer.setSize(width,height,ratio);
        },
        render(seconds:number) {
            group.rotation.y=-seconds/4;
            renderer.render(scene,camera);
        },
        dispose() { renderer.dispose(); geometry.dispose(); texture.dispose(); },
    };
}
