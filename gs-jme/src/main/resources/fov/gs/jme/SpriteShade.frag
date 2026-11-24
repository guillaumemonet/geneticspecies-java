#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_ColorMap;
uniform sampler2D m_ShadeTable;
uniform float m_MaxDistance;
uniform float m_Brightness;

varying vec2 texCoord;
varying float viewDepth;

void main() {
    vec4 c = texture2D(m_ColorMap, texCoord);
    vec3 k = texture2D(m_ShadeTable, vec2(clamp(viewDepth / m_MaxDistance, 0.0, 1.0), 0.5)).rgb * 2.0;
    gl_FragColor = vec4(min(c.rgb * k * (1.0 + m_Brightness / 128.0), vec3(1.0)), c.a);
}
