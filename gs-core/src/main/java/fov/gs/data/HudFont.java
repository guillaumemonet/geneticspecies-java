package fov.gs.data;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Police et icones de l'interface, rangees dans les fichiers {@code WinsizNNN} (une version
 * par largeur de vue).
 *
 * <p>Entree 6 : 100 LONG de decalages (depuis le debut de l'entree), puis les glyphes,
 * pixels ranges ligne par ligne, d'une hauteur commune ; entree 7 : largeur de chaque
 * glyphe (WORD). Chaque ligne est rangee de droite a gauche. Un pixel est une intensite
 * de 0 (transparent) a 0xBF (plein), que le jeu passe par une table de melange. Glyphes : 0-25 lettres a-z, 29-38 chiffres 0-9,
 * 39 « ! », 41 « . », 43 « : », 44 « - », 72 et suivants une icone par objet
 * d'inventaire (72 + n pour l'objet n : armes, pyramides, disque, cartes d'acces).
 */
public final class HudFont {

    public static final int GLYPHS = 100;
    public static final int FIRST_ICON = 72;
    /** Intensite pleine d'un pixel de glyphe. */
    public static final int FULL = 0xBF;
    private static final int GLYPH_DATA = 6;
    private static final int WIDTHS = 7;

    private final byte[] data;
    private final GsFile file;

    public HudFont(GsFile file) {
        this.file = file;
        this.data = file.payload();
    }

    /** Police de la plus grande vue presente (Winsiz320 de preference) ; null sinon. */
    public static HudFont read(Path dataDir) throws IOException {
        for (int w = 320; w >= 128; w -= 32) {
            Path p = dataDir.resolve("Winsiz" + w);
            if (java.nio.file.Files.exists(p)) {
                return new HudFont(GsFile.read(p));
            }
        }
        return null;
    }

    public int width(int glyph) {
        return Bytes.u16(data, file.pointer(WIDTHS) + 2 * glyph);
    }

    /** Glyphe {@code glyph} : intensites 0-0xBF, ligne par ligne ; null s'il est vide. */
    public IndexedImage glyph(int glyph) {
        if (glyph < 0 || glyph >= GLYPHS) {
            return null;
        }
        int base = file.pointer(GLYPH_DATA);
        int start = base + Bytes.s32(data, base + 4 * glyph);
        int end = glyph + 1 < GLYPHS ? base + Bytes.s32(data, base + 4 * (glyph + 1)) : nextEntry(base);
        int w = width(glyph);
        if (w <= 0 || end <= start) {
            return null;
        }
        int h = (end - start) / w;
        Bytes.require(data, start, w * h, file.name() + " glyphe " + glyph);
        // ranges de droite a gauche, comme les grandes textures murales : on les remet a l'endroit
        byte[] px = new byte[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                px[y * w + x] = data[start + y * w + (w - 1 - x)];
            }
        }
        return new IndexedImage(w, h, px);
    }

    private int nextEntry(int base) {
        int next = data.length;
        for (int i = 0; i < file.tableEntries(); i++) {
            int p = file.pointer(i);
            if (p > base && p < next) {
                next = p;
            }
        }
        return next;
    }

    /** Glyphe d'un caractere (lettres, chiffres, ponctuation courante) ; -1 si absent. */
    public static int glyphOf(char c) {
        char l = Character.toLowerCase(c);
        if (l >= 'a' && l <= 'z') {
            return l - 'a';
        }
        if (c >= '0' && c <= '9') {
            return 29 + c - '0';
        }
        return switch (c) {
            case '!' -> 39;
            case '.' -> 41;
            case ':' -> 43;
            case '-' -> 44;
            default -> -1;
        };
    }

    /** Icone de l'objet d'inventaire {@code item} (0-27) ; -1 sinon. */
    public static int iconOf(int item) {
        return item >= 0 && FIRST_ICON + item < GLYPHS ? FIRST_ICON + item : -1;
    }
}
