#import "Common/ShaderLib/GLSLCompat.glsllib"

// Assombrissement a la distance de Genetic Species : chaque canal est multiplie par le
// facteur de la ligne L de la table d'ombrage (x 2 : un facteur peut depasser 1), L etant
// lu dans la courbe calculee comme le jeu (LevelMap.shadeLevels).

uniform sampler2D m_Texture;
uniform sampler2D m_DepthTexture;
uniform sampler2D m_ShadeTable;
uniform float m_MaxDistance;
uniform vec2 m_FrustumNearFar;
// reglage « brightness » des menus : -48 a +48, ici un facteur de luminosite
uniform float m_Brightness;

varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float depth = texture2D(m_DepthTexture, texCoord).r;
    float n = m_FrustumNearFar.x;
    float f = m_FrustumNearFar.y;
    // profondeur de la vue : distance perpendiculaire, comme un moteur a lancer de rayons
    float z = 2.0 * n * f / (f + n - (2.0 * depth - 1.0) * (f - n));
    vec3 k = texture2D(m_ShadeTable, vec2(clamp(z / m_MaxDistance, 0.0, 1.0), 0.5)).rgb * 2.0;
    gl_FragColor = vec4(min(color.rgb * k * (1.0 + m_Brightness / 128.0), vec3(1.0)), color.a);
}
