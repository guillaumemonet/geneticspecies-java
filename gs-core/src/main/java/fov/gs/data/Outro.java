package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Sequence de fin {@code LevelFE.Objects}, jouee par le petit programme {@code LevelFE.Map}
 * (« GS-outtro ») que l'executable lance en quittant quand le niveau courant vaut 0xFE
 * ($1040E : Execute de « LevelFE.Map »), c'est-a-dire quand le joueur prend un ascenseur
 * vers 0xFE ($5EF08).
 *
 * <pre>
 * LONG taille du fichier, LONG nombre de blocs (11), LONG 0
 * blocs de 0x2830C octets :
 *   +0       image 640x256, 8 plans non entrelaces de 20480 octets
 *   +0x28000 palette 256 x RGB 8 bits
 *   +0x28300 LONG fondu d'entree, LONG attente, LONG fondu de sortie (images a 50 Hz)
 * les 5 derniers blocs portent le generique : 5 plans de 640x2048 (0x28000 octets
 *   chacun), puis a +0xC8000 sa palette de 32 x RGB
 * puis le module de musique (The Player 6.1, « CPLX_TP3gs-game over »)
 * </pre>
 *
 * Le lecteur montre les pages 0 a n-7, fait defiler le generique, puis montre la derniere
 * page (n-6, « GAME OVER »).
 */
public final class Outro {

    public static final int WIDTH = 640;
    public static final int PAGE_HEIGHT = 256;
    public static final int CREDITS_HEIGHT = 2048;
    /** Images par seconde des durees (balayage PAL). */
    public static final int TICKS_PER_SECOND = 50;
    private static final int BLOCK = 0x2830C;
    private static final int PLANE = 20480;
    private static final int CREDIT_PLANES = 5;
    private static final int CREDIT_PLANE = WIDTH / 8 * CREDITS_HEIGHT;
    private static final int CREDIT_BLOCKS = 5;

    /** Page : image, palette et durees en images a 50 Hz. */
    public record Page(IndexedImage image, int[] palette, int fadeIn, int hold, int fadeOut) {
    }

    private final List<Page> pages;
    private final IndexedImage credits;
    private final int[] creditsPalette;
    private final byte[] music;

    private Outro(List<Page> pages, IndexedImage credits, int[] creditsPalette, byte[] music) {
        this.pages = pages;
        this.credits = credits;
        this.creditsPalette = creditsPalette;
        this.music = music;
    }

    /** Fichier de la sequence de fin du dossier du jeu ; null s'il n'existe pas. */
    public static Path locate(Path dataDir) {
        for (String name : new String[] {"LevelFE.Objects", "Levelfe.Objects", "levelfe.objects"}) {
            Path p = dataDir.resolve(name);
            if (Files.exists(p)) {
                return p;
            }
        }
        return null;
    }

    public static Outro read(Path file) throws IOException {
        return parse(Files.readAllBytes(file));
    }

    public static Outro parse(byte[] d) {
        Bytes.require(d, 0, 12, "en-tete de LevelFE.Objects");
        int size = Bytes.s32(d, 0);
        int blocks = Bytes.s32(d, 4);
        if (size != d.length || blocks <= CREDIT_BLOCKS || blocks > 64) {
            throw new GsFormatException("LevelFE.Objects : taille " + size + " pour " + d.length
                    + " octets, " + blocks + " blocs");
        }
        Bytes.require(d, 12, blocks * BLOCK, "blocs de LevelFE.Objects");
        List<Page> pages = new ArrayList<>();
        for (int b = 0; b <= blocks - CREDIT_BLOCKS - 1; b++) {
            int o = 12 + b * BLOCK;
            pages.add(new Page(planar(d, o, WIDTH, PAGE_HEIGHT, 8, PLANE), rgb(d, o + 0x28000, 256),
                    Bytes.s32(d, o + 0x28300), Bytes.s32(d, o + 0x28304), Bytes.s32(d, o + 0x28308)));
        }
        int c = 12 + (blocks - CREDIT_BLOCKS) * BLOCK;
        IndexedImage credits = planar(d, c, WIDTH, CREDITS_HEIGHT, CREDIT_PLANES, CREDIT_PLANE);
        int[] creditsPalette = rgb(d, c + CREDIT_PLANES * CREDIT_PLANE, 1 << CREDIT_PLANES);
        int musicStart = 12 + blocks * BLOCK;
        byte[] music = java.util.Arrays.copyOfRange(d, musicStart, d.length);
        return new Outro(List.copyOf(pages), credits, creditsPalette, music);
    }

    /** Plans non entrelaces (un plan entier apres l'autre), bit 7 = pixel de gauche. */
    static IndexedImage planar(byte[] d, int offset, int w, int h, int planes, int planeSize) {
        byte[] px = new byte[w * h];
        int bytes = w / 8 * h;
        for (int p = 0; p < planes; p++) {
            int base = offset + p * planeSize;
            for (int i = 0; i < bytes; i++) {
                int b = d[base + i] & 0xFF;
                if (b == 0) {
                    continue;
                }
                for (int k = 0; k < 8; k++) {
                    if ((b & (0x80 >> k)) != 0) {
                        px[i * 8 + k] |= (byte) (1 << p);
                    }
                }
            }
        }
        return new IndexedImage(w, h, px);
    }

    private static int[] rgb(byte[] d, int offset, int colours) {
        int[] out = new int[colours];
        for (int i = 0; i < colours; i++) {
            int o = offset + i * 3;
            out[i] = (d[o] & 0xFF) << 16 | (d[o + 1] & 0xFF) << 8 | d[o + 2] & 0xFF;
        }
        return out;
    }

    /** Pages dans l'ordre du fichier ; la derniere (« GAME OVER ») suit le generique. */
    public List<Page> pages() {
        return pages;
    }

    /** Bande du generique, 640x2048, 32 couleurs. */
    public IndexedImage credits() {
        return credits;
    }

    public int[] creditsPalette() {
        return creditsPalette.clone();
    }

    /** Module de musique (The Player 6.1), non joue pour l'instant. */
    public byte[] music() {
        return music.clone();
    }
}
