package fov.gs.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fichier {@code LevelNN.Walls} : textures murales 128 x 128 en 8 bits.
 *
 * <p>Table de 258 pointeurs (voir {@link GsFile}) : les 256 premiers designent des
 * bandes de 4096 octets (0 = bande inutilisee), les deux derniers deux petites tables
 * non identifiees (128 et 1024 octets : animations ? correspondances ?).
 *
 * <p>Une bande contient 32 colonnes de 128 pixels, rangees colonne par colonne comme le
 * veut un moteur a lancer de rayons. Les bandes {@code 4t .. 4t+3} forment la texture
 * {@code t} : 64 textures au plus. Les colonnes sont stockees de droite a gauche ; on les
 * remet dans le sens de lecture (« DOOR SEAL » devient lisible).
 */
public final class WallTextures {

    public static final int STRIPS = 256;
    public static final int STRIPS_PER_TEXTURE = 4;
    public static final int MAX_TEXTURES = STRIPS / STRIPS_PER_TEXTURE;
    public static final int SIZE = 128;
    public static final int STRIP_COLUMNS = SIZE / STRIPS_PER_TEXTURE;
    public static final int STRIP_BYTES = STRIP_COLUMNS * SIZE;

    private final byte[] data;
    private final int[] stripOffsets = new int[STRIPS];
    private final String origin;

    public WallTextures(GsFile file) {
        this.data = file.payload();
        this.origin = file.name();
        if (file.tableEntries() < STRIPS) {
            throw new GsFormatException(origin + " : " + file.tableEntries() + " entrees, " + STRIPS + " attendues");
        }
        for (int i = 0; i < STRIPS; i++) {
            // Les bandes inutilisees valent 0, pas FFFFFFFF : relogees, elles viseraient la
            // premiere table annexe (entree 256), jamais une bande.
            int o = file.rawEntry(i) == 0 ? -1 : file.pointer(i);
            if (o != -1) {
                Bytes.require(data, o, STRIP_BYTES, origin + " bande " + i);
            }
            stripOffsets[i] = o;
        }
    }

    /** Vrai si au moins une des quatre bandes de la texture existe. */
    public boolean exists(int texture) {
        for (int s = 0; s < STRIPS_PER_TEXTURE; s++) {
            if (stripOffsets[texture * STRIPS_PER_TEXTURE + s] != -1) {
                return true;
            }
        }
        return false;
    }

    /** Numeros des textures presentes, dans l'ordre. */
    public List<Integer> present() {
        List<Integer> out = new ArrayList<>();
        for (int t = 0; t < MAX_TEXTURES; t++) {
            if (exists(t)) {
                out.add(t);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** Texture remise a l'endroit, lignes de haut en bas ; une bande absente reste a l'index 0. */
    public IndexedImage texture(int texture) {
        if (texture < 0 || texture >= MAX_TEXTURES) {
            throw new IndexOutOfBoundsException(origin + " : texture " + texture);
        }
        byte[] px = new byte[SIZE * SIZE];
        for (int s = 0; s < STRIPS_PER_TEXTURE; s++) {
            int o = stripOffsets[texture * STRIPS_PER_TEXTURE + s];
            if (o == -1) {
                continue;
            }
            for (int c = 0; c < STRIP_COLUMNS; c++) {
                int x = SIZE - 1 - (s * STRIP_COLUMNS + c);
                int col = o + c * SIZE;
                for (int y = 0; y < SIZE; y++) {
                    px[y * SIZE + x] = data[col + y];
                }
            }
        }
        return new IndexedImage(SIZE, SIZE, px);
    }
}
