package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Images rangees dans {@code GeneticSpecies.Exe} (executable AmigaOS, format hunk).
 *
 * <p>Le premier hunk de code contient aussi des donnees. On y trouve un cercle a anneaux
 * de 8 bits, dans une zone de 256 octets de large (adresse de chargement $3F300 pour un
 * hunk charge en $10000). C'est la meme image d'anneaux que les images 0x140 de
 * LevelNN.Explode (table de melange 2 : halo vert d'un projectile d'energie), et non un
 * reflet de lentille. Le code qui l'utilise n'a pas ete retrouve (adresse calculee).
 */
public final class ExecutableImages {

    private static final int HUNK_HEADER = 0x3F3;
    private static final int HUNK_CODE = 0x3E9;
    /** Ligne de la zone (pas de 256 octets) ou commence le cercle, depuis le debut du hunk. */
    private static final int RING_FIRST_ROW = 755;
    private static final int RING_LAST_ROW = 925;
    private static final int ROW = 256;

    private ExecutableImages() {
    }

    /** Premier hunk de code de l'executable. */
    static byte[] firstCodeHunk(byte[] exe) {
        if (exe.length < 32 || Bytes.s32(exe, 0) != HUNK_HEADER) {
            throw new GsFormatException("executable AmigaOS attendu (hunk 0x3F3)");
        }
        int o = 4;
        while (Bytes.s32(exe, o) != 0) {            // noms de bibliotheques residentes
            o += 4 + 4 * Bytes.s32(exe, o);
        }
        o += 4;
        int count = Bytes.s32(exe, o);
        o += 12 + 4 * count;                       // nombre, premier, dernier, tailles
        while (o + 8 <= exe.length) {
            int type = Bytes.s32(exe, o) & 0x3FFFFFFF;
            int longs = Bytes.s32(exe, o + 4);
            if (type == HUNK_CODE) {
                Bytes.require(exe, o + 8, longs * 4, "hunk de code");
                return java.util.Arrays.copyOfRange(exe, o + 8, o + 8 + longs * 4);
            }
            throw new GsFormatException("hunk de code attendu en premier, trouve 0x" + Integer.toHexString(type));
        }
        throw new GsFormatException("hunk de code introuvable");
    }

    /** Table de 256 couleurs de l'ecran de mort ($50B14 -> $61853, hunk charge en $10000). */
    private static final int DEATH_REMAP = 0x61853 - 0x10000;

    /**
     * Couleurs de l'ecran de mort : le jeu les met sur la diagonale de la table 15 de
     * LevelNN.Alpha ($50AC8, d0 = 1) ; le degrade rouge (0x50 a 0x5F) s'eclaircit, les autres
     * s'assombrissent. Null si l'executable n'a pas la table attendue.
     */
    public static byte[] deathRemap(Path exePath) throws IOException {
        byte[] hunk = firstCodeHunk(Files.readAllBytes(exePath));
        if (DEATH_REMAP + 256 > hunk.length) {
            return null;
        }
        byte[] t = java.util.Arrays.copyOfRange(hunk, DEATH_REMAP, DEATH_REMAP + 256);
        return (t[0x51] & 0xFF) == 0x52 && (t[0x5E] & 0xFF) == 0x5F ? t : null;
    }

    /**
     * Le cercle a anneaux, recadre sur ses pixels non nuls ; masque :
     * pixels non nuls. Null si l'executable n'a pas le cercle a l'emplacement attendu.
     */
    public static ObjectFrames.Frame ring(Path exePath) throws IOException {
        byte[] hunk = firstCodeHunk(Files.readAllBytes(exePath));
        int start = RING_FIRST_ROW * ROW;
        int end = (RING_LAST_ROW + 1) * ROW;
        if (end > hunk.length) {
            return null;
        }
        int minX = ROW;
        int maxX = -1;
        int minY = Integer.MAX_VALUE;
        int maxY = -1;
        for (int i = start; i < end; i++) {
            if (hunk[i] != 0) {
                int x = (i - start) % ROW;
                int y = (i - start) / ROW;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        int w = maxX - minX + 1;
        int h = maxY - minY + 1;
        // controle : un disque d'environ 80 a 100 pixels, presque carre
        if (maxX < 0 || w < 60 || w > 120 || Math.abs(w - h) > 8) {
            return null;
        }
        byte[] px = new byte[w * h];
        boolean[] opaque = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                byte b = hunk[start + (minY + y) * ROW + minX + x];
                px[y * w + x] = b;
                opaque[y * w + x] = b != 0;
            }
        }
        return new ObjectFrames.Frame(-1, new IndexedImage(w, h, px), opaque, 2);
    }
}
