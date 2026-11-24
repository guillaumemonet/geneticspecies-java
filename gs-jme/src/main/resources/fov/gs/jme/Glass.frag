#import "Common/ShaderLib/GLSLCompat.glsllib"

// Sprites de la table 15 en mode 24 bits ($5D8DA) : la couleur du sprite est ignoree,
// chaque canal du decor devient la moyenne du pixel et de son voisin de droite.

uniform sampler2D m_Texture;
uniform sampler2D m_Mask;
uniform float m_Step;
varying vec2 texCoord;

void main() {
    vec4 color = texture2D(m_Texture, texCoord);
    if (texture2D(m_Mask, texCoord).r > 0.5) {
        vec4 right = texture2D(m_Texture, texCoord + vec2(m_Step, 0.0));
        color = vec4((color.rgb + right.rgb) * 0.5, color.a);
    }
    gl_FragColor = color;
}
