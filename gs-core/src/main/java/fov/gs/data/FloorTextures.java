package fov.gs.data;

/**
 * Fichier {@code LevelNN.Floors} : textures de sol et de plafond.
 *
 * <p>Table de 32 pointeurs (voir {@link GsFile}) = 8 entrees de 4, puis un atlas de
 * 256 pixels de large, range ligne par ligne, par blocs de 256 x 256.
 *
 * <p>Chaque entree designe un bloc de 256 x 256 qui se raccorde sur ses bords. Ses quatre
 * pointeurs visent des quadrants de 128 x 128 de ce bloc, toujours dans l'ordre
 * bas-gauche, haut-gauche, haut-droit, haut-gauche. Ce n'est pas une animation (les
 * quatre images d'une entree se ressemblent ; les variantes allumee/eteinte d'un meme
 * motif sont des entrees distinctes). Le role exact des quadrants - choix selon la
 * parite de la case, sans doute - reste a confirmer dans le code d'origine.
 */
public final class FloorTextures {

    public static final int ENTRIES = 8;
    public static final int QUADRANTS = 4;
    public static final int QUADRANT = 128;
    public static final int SIZE = 256;

    private final byte[] data;
    private final int[][] offsets = new int[ENTRIES][QUADRANTS];
    private final String origin;

    public FloorTextures(GsFile file) {
        this.data = file.payload();
        this.origin = file.name();
        if (file.tableEntries() != ENTRIES * QUADRANTS) {
            throw new GsFormatException(origin + " : " + file.tableEntries() + " entrees, 32 attendues");
        }
        for (int e = 0; e < ENTRIES; e++) {
            for (int q = 0; q < QUADRANTS; q++) {
                int o = file.pointer(e * QUADRANTS + q);
                if (o != -1) {
                    Bytes.require(data, o, (QUADRANT - 1) * SIZE + QUADRANT, origin + " entree " + e);
                }
                offsets[e][q] = o;
            }
        }
        for (int e = 0; e < ENTRIES; e++) {
            if (exists(e)) {
                Bytes.require(data, blockOffset(e), SIZE * SIZE, origin + " bloc de l'entree " + e);
            }
        }
    }

    public boolean exists(int entry) {
        return offsets[entry][0] != -1;
    }

    /** Debut, dans la charge utile, du bloc 256 x 256 de l'entree (son quadrant haut-gauche). */
    public int blockOffset(int entry) {
        int min = Integer.MAX_VALUE;
        for (int o : offsets[entry]) {
            min = Math.min(min, o);
        }
        return min;
    }

    /** La texture complete de l'entree, 256 x 256. */
    public IndexedImage texture(int entry) {
        if (!exists(entry)) {
            throw new IllegalArgumentException(origin + " : entree " + entry + " vide");
        }
        byte[] px = new byte[SIZE * SIZE];
        System.arraycopy(data, blockOffset(entry), px, 0, px.length);
        return new IndexedImage(SIZE, SIZE, px);
    }

    /** Un quadrant 128 x 128 de l'entree, tel que la table le designe. */
    public IndexedImage quadrant(int entry, int q) {
        int o = offsets[entry][q];
        if (o == -1) {
            throw new IllegalArgumentException(origin + " : entree " + entry + " vide");
        }
        byte[] px = new byte[QUADRANT * QUADRANT];
        for (int y = 0; y < QUADRANT; y++) {
            System.arraycopy(data, o + y * SIZE, px, y * QUADRANT, QUADRANT);
        }
        return new IndexedImage(QUADRANT, QUADRANT, px);
    }
}
