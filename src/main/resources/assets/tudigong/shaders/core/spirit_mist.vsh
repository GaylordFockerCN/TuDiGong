#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 vUv;
out vec4 vData;
out vec3 vViewPos;
out vec3 vViewNormal;

void main() {
    vec4 mvPos = ModelViewMat * vec4(Position, 1.0);
    vUv = UV0;
    vData = Color;
    vViewPos = mvPos.xyz;
    vViewNormal = mat3(ModelViewMat) * Normal;
    gl_Position = ProjMat * mvPos;
}
