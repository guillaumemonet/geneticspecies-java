#import "Common/ShaderLib/GLSLCompat.glsllib"

// Assombrissement a la distance de Genetic Species : chaque couleur est multipliee par
// (1 - L/255), L etant lu dans la table calculee comme le jeu (LevelMap.shadeLevels).

uniform sampler2D m_Texture;
uniform sampler2D m_DepthTexture;
uniform sampler2D m_ShadeTable;
uniform float m_MaxDistance;
uniform vec2 m_FrustumNearFar;

varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    float depth = texture2D(m_DepthTexture, texCoord).r;
    float n = m_FrustumNearFar.x;
    float f = m_FrustumNearFar.y;
    // profondeur de la vue : distance perpendiculaire, comme un moteur a lancer de rayons
    float z = 2.0 * n * f / (f + n - (2.0 * depth - 1.0) * (f - n));
    float level = texture2D(m_ShadeTable, vec2(clamp(z / m_MaxDistance, 0.0, 1.0), 0.5)).r;
    gl_FragColor = vec4(color.rgb * (1.0 - level), color.a);
}
