package fov.gs.data;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Fichier {@code LevelNN.Floors} : textures de sol et de plafond, 256 x 256 en 8 bits.
 *
 * <p>Table de 32 pointeurs (voir {@link GsFile}), puis un atlas de 256 pixels de large,
 * range ligne par ligne, par blocs de 256 x 256 (64 Ko). D'apres le code du jeu :
 * <pre>
 *  entrees  0..15  sol      : entree 4v + m = variante v, moitie m
 *  entrees 16..31  plafond  : idem
 * </pre>
 * Les variantes (entrees 0, 4, 8, 12) sont les sols des zones du niveau, choisis par les
 * lignes de declencheurs du plan ($54208, voir {@link LevelMap#floorVariants()}). Un
 * minuteur les fait aussi defiler (index + 4 modulo 16) quand la periode lue dans
 * l'en-tete du niveau est non nulle ($531FA ; seul le plafond du niveau 05).
 *
 * <p>Chaque pointeur vise le <em>milieu</em> d'un bloc (+0x8000) : le moteur indexe la
 * texture par un deplacement signe de 16 bits, couvrant ainsi le bloc entier. Les
 * entrees intermediaires (1, 2, 3, 5...) ne sont pas lues par ce code.
 */
public final class FloorTextures {

    public static final int ENTRIES = 32;
    public static final int FRAMES = 4;
    public static final int SIZE = 256;
    public static final int BLOCK = SIZE * SIZE;
    private static final int FLOOR = 0;
    private static final int CEILING = 16;

    private final GsFile file;
    private final byte[] data;

    public FloorTextures(GsFile file) {
        this.file = file;
        this.data = file.payload();
        if (file.tableEntries() != ENTRIES) {
            throw new GsFormatException(file.name() + " : " + file.tableEntries() + " entrees, 32 attendues");
        }
        for (int first : new int[]{FLOOR, CEILING}) {
            for (int f = 0; f < FRAMES; f++) {
                int b = blockOf(first + 4 * f);
                if (b != -1) {
                    Bytes.require(data, b, BLOCK, file.name() + " image " + f);
                }
            }
        }
    }

    /** Debut du bloc vise par l'entree, -1 si l'entree est nulle. */
    private int blockOf(int entry) {
        int raw = file.rawEntry(entry);
        if (raw == -1) {
            return -1;
        }
        if ((raw & 0xFFFF) != 0x8000) {
            throw new GsFormatException(file.name() + " : entree " + entry + " = 0x" + Integer.toHexString(raw)
                    + ", milieu de bloc attendu");
        }
        return file.dataBase() + raw - 0x8000;
    }

    /**
     * Variantes du sol (entrees 0, 4, 8, 12), dans l'ordre : la variante v est choisie par
     * les lignes de declencheurs du plan ({@link LevelMap#floorVariants()}) ; si l'en-tete
     * du niveau donne une periode, le jeu les fait defiler dans le temps.
     */
    public List<IndexedImage> floorVariants() {
        return frames(FLOOR);
    }

    /** Variantes du plafond (entrees 16, 20, 24, 28). */
    public List<IndexedImage> ceilingVariants() {
        return frames(CEILING);
    }

    private List<IndexedImage> frames(int first) {
        List<IndexedImage> out = new ArrayList<>();
        for (int f = 0; f < FRAMES; f++) {
            int b = blockOf(first + 4 * f);
            if (b == -1) {
                break;
            }
            out.add(block(b));
        }
        if (out.isEmpty()) {
            throw new GsFormatException(file.name() + " : aucune image en entree " + first);
        }
        return out;
    }

    /** Tous les blocs de l'atlas, y compris ceux que le niveau n'utilise qu'en cours de jeu. */
    public List<IndexedImage> allBlocks() {
        TreeSet<Integer> starts = new TreeSet<>();
        for (int b = file.dataBase(); b + BLOCK <= data.length; b += BLOCK) {
            starts.add(b);
        }
        List<IndexedImage> out = new ArrayList<>();
        for (int b : starts) {
            out.add(block(b));
        }
        return out;
    }

    private IndexedImage block(int start) {
        byte[] px = new byte[BLOCK];
        System.arraycopy(data, start, px, 0, BLOCK);
        return new IndexedImage(SIZE, SIZE, px);
    }
}
