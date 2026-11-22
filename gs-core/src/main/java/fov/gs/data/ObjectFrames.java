package fov.gs.data;

/**
 * Fichier {@code LevelNN.Objects} : images des sprites (ennemis, objets, armes du joueur).
 *
 * <p>Table de 0xDA6 pointeurs (voir {@link GsFile}), indexee par numero d'image. Les
 * animations du jeu avancent d'un numero au suivant jusqu'a une entree nulle. Plages
 * observees dans le code de l'executable et dans les images :
 * <pre>
 *  0x000-0x0FF  objets, effets, explosions ; 46 octets de description precedent la
 *               premiere image ($5E784)
 *  0x900-0xCFF  ennemis, 64 images par type : 8 directions (colonne 0 = de face, 2 =
 *               profil tourne vers la droite, 4 = de dos) x 8 poses (rangees 0-4 marche,
 *               5 touche, 6 tir, 7 mort) ; 108 octets de description avant la premiere image
 *  0xD00-0xD7F  portes et panneaux plats (ascenseurs, portes, grilles, encadrements) avec
 *               leurs images d'ouverture ; voir {@link LevelMap.Placement}
 *  0xD80-...    autre chose que des images
 * </pre>
 * Le sens gauche-droite des colonnes n'est pas encore confirme (aucune inscription dans
 * les sprites pour trancher) : la colonne 0 est placee a gauche.
 *
 * Une image :
 * <pre>
 *  0  WORD   largeur L en colonnes
 *  2  3 oct. non identifies (le dernier vaut souvent 0, 1, 9... : table de transparence ?)
 *  5  L WORD decalage de chaque colonne depuis le debut de l'image, FFFF = colonne vide
 *            (les donnees des colonnes sont rangees de la derniere a la premiere)
 *  colonne : segments [y][n][n pixels], au moins un, tant que l'octet suivant n'est pas 0
 * </pre>
 * Les pixels non couverts par un segment sont transparents. Des octets nuls de bourrage
 * peuvent suivre le terminateur d'une colonne.
 */
public final class ObjectFrames {

    /** Limite au-dela de laquelle les entrees ne sont plus des images. */
    public static final int FRAME_LIMIT = 0xD80;
    /** Hauteur de la boite de toute image : celle d'un mur, du plafond (ligne 0) au sol. */
    public static final int BOX = 128;
    public static final int MAX_WIDTH = 320;

    /** Image a palette et masque d'opacite. */
    public record Frame(int number, IndexedImage image, boolean[] opaque, int flags) {
    }

    /**
     * Description d'un type d'objet (46 octets avant sa premiere image). Champs etablis en
     * comparant les plages aux images :
     * <pre>
     *  +0x08 WORD  numero du type
     *  +0x16 WORD  resistance (120, 200, 500... : points de vie ?)
     *  +0x18 WORD  premiere image de destruction / ramassage   (0 = aucune)
     *  +0x1A WORD  derniere image de destruction / ramassage
     *  +0x1C WORD  premiere image de l'animation au repos      (0 et 0 = pas d'animation)
     *  +0x1E WORD  derniere image de l'animation au repos
     * </pre>
     * Un type dont la propre image a une largeur nulle est invisible : declencheur ou
     * emetteur (il n'a qu'une plage de destruction).
     */
    public record ObjectType(int number, int strength, int destroyFirst, int destroyLast, int idleFirst,
            int idleLast) {

        public boolean hasIdleAnimation() {
            return idleLast > idleFirst;
        }
    }

    public static final int OBJECT_DESCRIPTOR = 0x2E;
    /** 64 images par ennemi : 8 directions (colonnes) x 8 poses ; rangee 7 = mort. */
    public static final int ENEMY_FRAMES = 64;
    public static final int DIRECTIONS = 8;

    /** Descripteur d'un type d'objet (0x00-0xFF). */
    public ObjectType objectType(int type) {
        if (type < 0 || type > 0xFF || !exists(type)) {
            throw new IllegalArgumentException(file.name() + " : type d'objet 0x" + Integer.toHexString(type));
        }
        int o = file.pointer(type) - OBJECT_DESCRIPTOR;
        Bytes.require(data, o, OBJECT_DESCRIPTOR, file.name() + " descripteur 0x" + Integer.toHexString(type));
        return new ObjectType(Bytes.u16(data, o + 0x08), Bytes.u16(data, o + 0x16), Bytes.u16(data, o + 0x18),
                Bytes.u16(data, o + 0x1A), Bytes.u16(data, o + 0x1C), Bytes.u16(data, o + 0x1E));
    }

    /** Vrai si l'image existe et n'est pas vide (largeur non nulle). */
    public boolean visible(int number) {
        if (!exists(number)) {
            return false;
        }
        int o = file.pointer(number);
        return o + 2 <= data.length && Bytes.u16(data, o) != 0;
    }

    private final GsFile file;
    private final byte[] data;

    public ObjectFrames(GsFile file) {
        this.file = file;
        this.data = file.payload();
    }

    public int entries() {
        return Math.min(file.tableEntries(), FRAME_LIMIT);
    }

    public boolean exists(int number) {
        return number < entries() && file.pointer(number) != -1;
    }

    /** Decode l'image ; leve {@link GsFormatException} si l'entree n'en est pas une. */
    public Frame frame(int number) {
        int o = file.pointer(number);
        String what = file.name() + " image 0x" + Integer.toHexString(number);
        if (o == -1) {
            throw new IllegalArgumentException(what + " absente");
        }
        Bytes.require(data, o, 5, what);
        int width = Bytes.u16(data, o);
        if (width == 0 || width > MAX_WIDTH) {
            throw new GsFormatException(what + " : largeur " + width);
        }
        Bytes.require(data, o + 5, 2 * width, what);
        int flags = Bytes.u8(data, o + 2) << 16 | Bytes.u8(data, o + 3) << 8 | Bytes.u8(data, o + 4);

        // Toutes les images s'inscrivent dans une boite de BOX lignes comptees depuis le haut,
        // la derniere ligne etant le sol (verifie : aucun pixel sous la ligne 128 dans les
        // 7708 images des 19 niveaux). Un objet court est donc au plafond ou au sol selon y.
        int height = BOX;
        for (int c = 0; c < width; c++) {
            int col = Bytes.u16(data, o + 5 + 2 * c);
            if (col == 0xFFFF) {
                continue;
            }
            int a = o + col;
            do {
                Bytes.require(data, a, 2, what);
                int y = Bytes.u8(data, a);
                int n = Bytes.u8(data, a + 1);
                height = Math.max(height, y + n);
                a += 2 + n;
                Bytes.require(data, a, 1, what);
            } while (data[a] != 0);
        }

        byte[] px = new byte[width * height];
        boolean[] opaque = new boolean[width * height];
        for (int c = 0; c < width; c++) {
            int col = Bytes.u16(data, o + 5 + 2 * c);
            if (col == 0xFFFF) {
                continue;
            }
            int x = c;
            int a = o + col;
            do {
                int y = Bytes.u8(data, a);
                int n = Bytes.u8(data, a + 1);
                Bytes.require(data, a + 2, n, what);
                for (int k = 0; k < n; k++) {
                    px[(y + k) * width + x] = data[a + 2 + k];
                    opaque[(y + k) * width + x] = true;
                }
                a += 2 + n;
            } while (data[a] != 0);
        }
        return new Frame(number, new IndexedImage(width, height, px), opaque, flags);
    }
}
