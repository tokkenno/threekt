import {Color, ColorSpace, Mesh, Uniform, Uniforms, UniformsGroup} from 'threekt';
import {BoxGeometry, TetrahedronGeometry} from 'threekt/geometry';
import {Vector3} from 'threekt/math';
import {GLSLVersion, RawShaderMaterial} from 'threekt/render-gl';
import crateUrl from './assets/crate.gif';
import colorVertex from './shaders/ubo-color.vert.glsl?raw';
import colorFragment from './shaders/ubo-color.frag.glsl?raw';
import textureVertex from './shaders/ubo-texture.vert.glsl?raw';
import textureFragment from './shaders/ubo-texture.frag.glsl?raw';
import {loadImageTexture} from './loadImageTexture';
import {orbitExample} from './orbitExample';

export async function createExample(canvas: HTMLCanvasElement) {
    const view = orbitExample(canvas, [0, 0, 25], [0, 0, 0], 45, 0.1, 100);
    const texture = await loadImageTexture(crateUrl);
    texture.colorSpace = ColorSpace.SRGB;
    const tetrahedron = new TetrahedronGeometry(1, 0);
    const cube = new BoxGeometry();

    const cameraBlock = new UniformsGroup()
        .add(new Uniform(view.camera.projectionMatrix))
        .add(new Uniform(view.camera.matrixWorldInverse));
    cameraBlock.name = 'ViewData';
    const lightBlock = new UniformsGroup()
        .add(new Uniform(new Vector3(0, 0, 10)))
        .add(new Uniform(Color.fromHex(0x7c7c7c)))
        .add(new Uniform(Color.fromHex(0xd5d5d5)))
        .add(new Uniform(Color.fromHex(0xe7e7e7)))
        .add(new Uniform(64));
    lightBlock.name = 'LightingData';

    function material(vertex: string, fragment: string, uniforms: Uniforms) {
        const shader = new RawShaderMaterial(vertex, fragment, uniforms);
        shader.glslVersion = GLSLVersion.GLSL3;
        shader.uniformsGroups = [cameraBlock, lightBlock];
        return shader;
    }

    const textureMaterial = material(textureVertex, textureFragment, new Uniforms().set('diffuseMap', new Uniform(texture)));
    const colorMaterials: RawShaderMaterial[] = [];
    const meshes: Mesh[] = [];
    for (let index = 0; index < 200; index++) {
        const colored = index % 2 === 0;
        const shader = colored ? material(colorVertex, colorFragment,
            new Uniforms().set('color', new Uniform(Color.fromHex(Math.floor(Math.random() * 0xffffff))))) : textureMaterial;
        if (colored) colorMaterials.push(shader);
        const mesh = new Mesh(colored ? tetrahedron : cube, shader);
        mesh.scale.setScalar(1 + Math.random() * 0.5);
        mesh.rotation.set(Math.random() * Math.PI, Math.random() * Math.PI, Math.random() * Math.PI);
        mesh.position.set(Math.random() * 40 - 20, Math.random() * 40 - 20, Math.random() * 20 - 10);
        view.scene.add(mesh);
        meshes.push(mesh);
    }

    let last = 0;
    return view.frame(seconds => {
        for (const mesh of meshes) {
            mesh.rotation.x += (seconds - last) * 0.5;
            mesh.rotation.y += (seconds - last) * 0.3;
        }
        last = seconds;
    }, () => {
        tetrahedron.dispose();
        cube.dispose();
        texture.dispose();
        textureMaterial.dispose();
        colorMaterials.forEach(shader => shader.dispose());
        cameraBlock.dispose();
        lightBlock.dispose();
    });
}
