package fov.gs.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Fichier {@code TrueGenetic.24Bit} (« Genetic_Species.True 24Bit Alpha ») : les tables de
 * melange du mode carte graphique 24 bits ($5FF60). Apres un en-tete de 42 octets, 18
 * tables de 256 x 256 entrees de 4 octets {@code [B, G, R, 0]} (le jeu les remet dans
 * l'ordre de son ecran en $5FF20).
 *
 * <p>Deux familles, que le jeu associe a chaque table de LevelNN.Alpha d'apres les octets
 * T[0x7F7F] et T[0x7F80] de celle-ci, sa « signature » ($5FFA6) :
 * <ul>
 * <li>tables de sprites ($56478) : par canal, {@code sortie_c = T[s][entree_c].c}, s etant
 * l'index du pixel de sprite et entree_c la valeur du canal deja a l'ecran (le trace lit
 * les trois octets de l'ecran un par un, $51D1A) ; ce sont les fonctions exactes que les
 * tables 8 bits approchent dans les 256 couleurs de la palette ;</li>
 * <li>tables d'ombrage ($5647C) : {@code T[niveau][index de palette]} = couleur ombree.</li>
 * </ul>
 */
public final class TrueColorTables {

    public static final String FILE = "TrueGenetic.24Bit";
    private static final int HEADER = 42;
    private static final int TABLE = 256 * 256 * 4;

    private final byte[] data;
    private final int tables;

    public TrueColorTables(byte[] data) {
        if (data.length < HEADER
                || !new String(data, 0, 32, StandardCharsets.ISO_8859_1).startsWith("Genetic_Species.True 24Bit Alpha")) {
            throw new GsFormatException(FILE + " : en-tete inattendu");
        }
        this.data = data;
        this.tables = (data.length - HEADER) / TABLE;
    }

    /** Le fichier du dossier de donnees, ou null s'il n'y est pas. */
    public static TrueColorTables readIfPresent(Path dataDir) throws IOException {
        Path p = dataDir.resolve(FILE);
        return Files.exists(p) ? new TrueColorTables(Files.readAllBytes(p)) : null;
    }

    public int tableCount() {
        return tables;
    }

    /**
     * Tables 24 bits [sprites, ombrage] associees a une table 8 bits dont T[0x7F7F] = lo et
     * T[0x7F80] = hi, dans l'ordre des comparaisons du jeu ($5FFA6 a $6005A) ; null si
     * aucun cas ne correspond.
     */
    public static int[] pairFor(int lo, int hi) {
        int[] r = switch (lo) {
            case 0xF7 -> new int[]{6, 0};
            case 0x77 -> new int[]{7, 1};
            case 0x7E -> new int[]{8, 2};
            case 0x4E -> new int[]{9, 5};
            case 0x2D -> new int[]{10, 10};
            case 0xF3 -> new int[]{11, 11};
            case 0x6F -> new int[]{12, 12};
            case 0x2C -> new int[]{13, 13};
            case 0xF0 -> new int[]{14, 14};
            case 0x5F -> new int[]{4, 4};
            case 0x5A -> new int[]{3, 3};
            default -> null;
        };
        if (r != null) {
            return r;
        }
        return switch (hi << 8 | lo) {
            case 0x7F7F -> new int[]{15, 15};
            case 0x777F -> new int[]{16, 18};
            case 0x797F -> new int[]{17, 17};
            default -> null;
        };
    }

    public boolean exists(int table) {
        return table >= 0 && table < tables;
    }

    /** Sortie du canal {@code ch} (0 = R, 1 = G, 2 = B) pour l'index {@code s} et l'entree {@code v}. */
    public int channel(int table, int s, int v, int ch) {
        return data[HEADER + table * TABLE + (s * 256 + v) * 4 + (2 - ch)] & 0xFF;
    }

    /** Couleur 0xRRGGBB de l'entree (s, v) : tables d'ombrage, v = index de palette. */
    public int rgb(int table, int s, int v) {
        return channel(table, s, v, 0) << 16 | channel(table, s, v, 1) << 8 | channel(table, s, v, 2);
    }
}
