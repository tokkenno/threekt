# Module threekt-math

The pure math of the engine: vectors, matrices, quaternions, Euler angles, bounding volumes, rays, planes,
triangles, frustums, coordinate conversions and interpolants. It has no dependencies, so it can be used without
the scene graph. Members that need core types, such as `Box3.setFromObject` or `Vector3.project`, are static
methods of core classes such as `CoreBox3` and `CoreVector3`.

npm: `threekt/math`. Gradle: `:engine:math`.
