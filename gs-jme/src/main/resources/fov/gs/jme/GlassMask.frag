#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_ColorMap;
uniform sampler2D m_DepthTexture;
uniform vec2 m_InvResolution;
varying vec2 texCoord;

void main() {
    if (texture2D(m_ColorMap, texCoord).a < 0.5) {
        discard;                                   // hors de la forme du sprite
    }
    float scene = texture2D(m_DepthTexture, gl_FragCoord.xy * m_InvResolution).r;
    if (gl_FragCoord.z > scene + 0.00001) {
        discard;                                   // derriere un mur ou un autre sprite
    }
    gl_FragColor = vec4(1.0);
}
