package fr.eloane.gs.data;

/**
 * Palette 256 couleurs d'un niveau, stockee dans le fichier Map en 256 mots 0RGB de
 * 32 bits (octet de poids fort nul, puis rouge, vert, bleu sur 8 bits).
 *
 * <p>Elle est organisee en rampes (gris, verts, jaunes, bleus...) : c'est ce qui permet
 * au moteur d'assombrir un texel en se deplacant dans sa rampe.
 */
public final class Palette {

    public static final int SIZE = 256;
    public static final int BYTES = SIZE * 4;

    private final int[] rgb;

    private Palette(int[] rgb) {
        this.rgb = rgb;
    }

    /** Lit 256 entrees 0RGB a partir de {@code offset}. */
    public static Palette read0rgb(byte[] data, int offset) {
        Bytes.require(data, offset, BYTES, "Palette");
        int[] rgb = new int[SIZE];
        for (int i = 0; i < SIZE; i++) {
            rgb[i] = Bytes.s32(data, offset + 4 * i) & 0xFFFFFF;
        }
        return new Palette(rgb);
    }

    /** Couleur {@code 0xRRGGBB} de l'index. */
    public int rgb(int index) {
        return rgb[index];
    }

    /** Copie des 256 couleurs {@code 0xRRGGBB}. */
    public int[] toArray() {
        return rgb.clone();
    }
}
