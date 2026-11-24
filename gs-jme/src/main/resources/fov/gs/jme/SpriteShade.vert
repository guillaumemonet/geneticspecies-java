#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform mat4 g_WorldViewProjectionMatrix;
uniform mat4 g_WorldViewMatrix;

attribute vec3 inPosition;
attribute vec2 inTexCoord;

varying vec2 texCoord;
varying float viewDepth;

void main() {
    texCoord = inTexCoord;
    // distance perpendiculaire, comme Shade.frag
    viewDepth = -(g_WorldViewMatrix * vec4(inPosition, 1.0)).z;
    gl_Position = g_WorldViewProjectionMatrix * vec4(inPosition, 1.0);
}
