in vec3 position;
in mat4 instanceMatrix;

uniform mat4 modelMatrix;
uniform mat4 modelViewMatrix;
uniform mat4 projectionMatrix;
uniform vec3 cameraPos;

out vec4 vScreenPosition;
out mat4 vInstanceToViewMatrix;

void main() {
	vec4 mvPosition = modelViewMatrix * instanceMatrix * vec4( position, 1.0 );

	gl_Position = projectionMatrix * mvPosition;
	vScreenPosition = vec4( gl_Position.xy, 0.0, gl_Position.w );
	vInstanceToViewMatrix = modelViewMatrix * instanceMatrix;
}
