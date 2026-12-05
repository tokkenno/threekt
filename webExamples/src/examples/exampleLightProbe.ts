import {Color, CubeTexture, Float32BufferAttribute, LightProbe, Mesh, MeshBasicMaterial, Scene} from 'threekt';
import {SphereGeometry} from 'threekt/geometry';
import {SphericalHarmonics3, Vector3} from 'threekt/math';

export function probeFromCubeTexture(texture: CubeTexture) {
    const sh = new SphericalHarmonics3();
    const coefficients = sh.coefficientArray;
    const basis = new Float64Array(9);
    const coordinate = new Vector3();
    const direction = new Vector3();
    const color = new Color(0, 0, 0);
    const linear = new Vector3();
    const canvas = document.createElement('canvas');
    const context = canvas.getContext('2d', { willReadFrequently: true })!;
    let totalWeight = 0;

    // Project the texels onto the SH basis using their solid angles, as in LightProbeGenerator.
    // The face coordinates follow Threekt's cube sampling convention.
    texture.images.forEach((face, index) => {
        const image = face.image as HTMLImageElement;
        const size = image.naturalWidth;
        canvas.width = canvas.height = size;
        context.drawImage(image, 0, 0);
        const pixels = context.getImageData(0, 0, size, size).data;
        const step = 2 / size;
        for (let pixel = 0; pixel < size * size; pixel++) {
            const col = -1 + (pixel % size + 0.5) * step;
            const row = 1 - (Math.floor(pixel / size) + 0.5) * step;
            switch (index) {
                case 0: coordinate.set(1, row, -col); break;
                case 1: coordinate.set(-1, row, col); break;
                case 2: coordinate.set(col, 1, -row); break;
                case 3: coordinate.set(col, -1, row); break;
                case 4: coordinate.set(col, row, 1); break;
                case 5: coordinate.set(-col, row, -1); break;
            }
            const lengthSq = coordinate.lengthSq();
            const weight = 4 / (Math.sqrt(lengthSq) * lengthSq);
            totalWeight += weight;

            const offset = pixel * 4;
            color.setRGB(pixels[offset] / 255, pixels[offset + 1] / 255, pixels[offset + 2] / 255)
                .convertSRGBToLinear();
            linear.set(color.r, color.g, color.b);
            SphericalHarmonics3.getBasisAt(direction.copyFrom(coordinate).normalize(), basis);
            for (let band = 0; band < coefficients.length; band++) {
                coefficients[band].addScaledVector(linear, basis[band] * weight);
            }
        }
    });
    return new LightProbe(sh.scale(4 * Math.PI / totalWeight));
}

export function addProbePreview(scene: Scene, probe: LightProbe, size = 1) {
    const geometry = new SphereGeometry(size, 32, 16);
    const normals = geometry.getAttribute('normal') as Float32BufferAttribute;
    const colors = new Float32Array(normals.count * 3);
    const normal = new Vector3();
    const irradiance = new Vector3();
    for (let index = 0; index < normals.count; index++) {
        normal.set(normals.getX(index), normals.getY(index), normals.getZ(index));
        probe.sh.getIrradianceAt(normal, irradiance).multiplyScalar(1 / Math.PI);
        colors.set([irradiance.x, irradiance.y, irradiance.z], index * 3);
    }
    geometry.setAttribute('color', new Float32BufferAttribute(colors, 3));
    const material = new MeshBasicMaterial();
    material.vertexColors = true;
    const mesh = new Mesh(geometry, material);
    mesh.position.copyFrom(probe.position);
    scene.add(mesh);
    return material;
}

