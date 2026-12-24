// Compartido por la app (OpenGL ES 2/3) y la vista previa (WebGL).
attribute vec3 aPosition;   // int16; se multiplica por uScale
attribute vec2 aMatAo;      // material, oclusión (0..255)
attribute vec3 aNormal;

uniform mat4 uViewProjection;
uniform mat4 uModel;
uniform float uScale;

varying vec3 vWorld;
varying vec3 vNormal;
varying vec3 vObject;
varying float vAo;
varying float vMaterial;

void main() {
    vec3 position = aPosition * uScale;
    vec4 world = uModel * vec4(position, 1.0);
    vWorld = world.xyz;
    vObject = position;
    // uModel solo gira, refleja y escala uniforme: sirve también para normales.
    vNormal = mat3(uModel[0].xyz, uModel[1].xyz, uModel[2].xyz) * aNormal;
    vMaterial = aMatAo.x;
    vAo = aMatAo.y / 255.0;
    gl_Position = uViewProjection * world;
}
