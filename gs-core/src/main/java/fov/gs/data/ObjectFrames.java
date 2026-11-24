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
 * La colonne 0 est a gauche : l'afficheur des sprites ($55A3A) lit la table des colonnes
 * avec un indice qui part de 0 au bord gauche (centre - largeur/2) et croit avec la colonne
 * de l'ecran (adresse + 1 dans la ligne de 320 octets).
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
     *  +0x12 WORD  periode en ticks des animations a intervalles aleatoires (bit 4)
     *  +0x1C WORD  premiere image de l'animation (0 et 0 = pas d'animation)
     *  +0x1E WORD  derniere image de l'animation
     *  +0x23 BYTE  comportement ($5E8A6, $5E8D6) :
     *                bit 3 : animation en boucle (le jeu fait tourner les pointeurs de la
     *                        table, $526D8) - gemmes, croix de soin
     *                bit 4 : animation a intervalles aleatoires de periode +0x12 - lampes
     *                aucun : animation declenchee - ouverture des portes 0xD00+
     *  +0x22 BYTE  classe : 02 objet d'inventaire (0xE0-0xFF : armes, cartes...), 04 energie
     *              (gemmes), 08 soin (croix), 00 decor ; pour les trois premieres, +0x16
     *              est une quantite (120 pour la gemme et la croix, 150 ou 400 pour des armes)
     *  +0x25 BYTE  bit 3 : objet solide ; au chargement le jeu pose le bit 0800 (bloque)
     *              sur sa case et ses 4 voisines ($5E958) - reservoirs, lampes, portes ;
     *              absent pour les objets a ramasser et les encadrements ;
     *              bit 4 : touche par les projectiles ($577D8) ; bit 2 : touche par les
     *              souffles d'explosion ($556C4)
     * </pre>
     * Un type dont la propre image a une largeur nulle est invisible : declencheur ou
     * emetteur (il n'a qu'une plage de destruction).
     */
    public record ObjectType(int number, int strength, int destroyFirst, int destroyLast, int idleFirst,
            int idleLast, int behaviour, int period, int physics, int itemClass) {

        /** Classe +0x22 : objet d'inventaire (armes, cartes d'acces, objets 0xE0-0xFF). */
        public static final int ITEM = 0x02;
        /** Classe +0x22 : energie (gemmes). */
        public static final int ENERGY = 0x04;
        /** Classe +0x22 : soin (croix). */
        public static final int HEALTH = 0x08;

        /**
         * Objet que le joueur ramasse : classe 02, 04 ou 08 et non solide. Verifie sur les
         * types places des 19 niveaux : 175 objets d'inventaire, 237 gemmes, 174 soins,
         * tous visibles et non solides ; tout le reste est en classe 00.
         */
        public boolean pickup() {
            return (itemClass == ITEM || itemClass == ENERGY || itemClass == HEALTH) && !solid();
        }

        /** Objet qui bloque sa case et ses 4 voisines. */
        public boolean solid() {
            return (physics & 0x08) != 0;
        }

        /** Touche par les projectiles (bit 4 de +0x25, $577D8). */
        public boolean shootable() {
            return (physics & 0x10) != 0;
        }

        /** Touche par les souffles d'explosion (bit 2 de +0x25, $556C4). */
        public boolean blastable() {
            return (physics & 0x04) != 0;
        }

        public boolean hasIdleAnimation() {
            return idleLast > idleFirst;
        }

        public boolean loops() {
            return (behaviour & 0x08) != 0;
        }

        public boolean randomlyAnimated() {
            return (behaviour & 0x10) != 0 && period != 0;
        }

        /** Plage d'images jouee sur evenement (ouverture d'une porte). */
        public boolean triggered() {
            return hasIdleAnimation() && !loops() && !randomlyAnimated();
        }
    }

    public static final int OBJECT_DESCRIPTOR = 0x2E;
    /** 64 images par ennemi : 8 directions (colonnes) x 8 poses ; rangee 7 = mort. */
    public static final int ENEMY_FRAMES = 64;
    public static final int DIRECTIONS = 8;

    /** Descripteur d'un type d'objet (0x00-0xFF) ou de porte (0xD00-0xD7F). */
    /**
     * Octets de la fiche de 46 octets qui precede l'image {@code number}, quelle que soit sa
     * plage (sert aux projectiles de Explode : +0x08 image en vol, +0x18/+0x1A impact,
     * +0x1C/+0x1E vol, +0x28 rayon d'explosion en cases, +0x29 degats de zone, +0x2C
     * cadence, $53C12) ; null si l'entree manque.
     */
    public byte[] descriptor(int number) {
        if (!exists(number)) {
            return null;
        }
        int o = file.pointer(number) - OBJECT_DESCRIPTOR;
        if (o < 0) {
            return null;
        }
        return java.util.Arrays.copyOfRange(data, o, o + OBJECT_DESCRIPTOR);
    }

    public ObjectType objectType(int type) {
        boolean object = type >= 0 && type <= 0xFF;
        boolean door = type >= 0xD00 && type < FRAME_LIMIT;
        if (!(object || door) || !exists(type)) {
            throw new IllegalArgumentException(file.name() + " : type d'objet 0x" + Integer.toHexString(type));
        }
        int o = file.pointer(type) - OBJECT_DESCRIPTOR;
        Bytes.require(data, o, OBJECT_DESCRIPTOR, file.name() + " descripteur 0x" + Integer.toHexString(type));
        return new ObjectType(Bytes.u16(data, o + 0x08), Bytes.u16(data, o + 0x16), Bytes.u16(data, o + 0x18),
                Bytes.u16(data, o + 0x1A), Bytes.u16(data, o + 0x1C), Bytes.u16(data, o + 0x1E),
                Bytes.u8(data, o + 0x23), (short) Bytes.u16(data, o + 0x12), Bytes.u8(data, o + 0x25),
                Bytes.u8(data, o + 0x22));
    }

    /**
     * Evenements sonores. Les entrees 0xDA0 a 0xDA5 de la table visent six tableaux d'un
     * octet par numero d'objet (0 a 0xDA5) : le son de LevelNN.Samples joue par l'objet
     * lors de l'evenement, 0 = aucun. Le jeu les copie en $5649E ($5E22E), y recopie les
     * tables 0x800-0x805 de LevelNN.Explode pour les objets 0x100+, et les lit en $5230C
     * avec d0 = ordinal + 1. Sens lus dans le code (appelants de $522E0-$52306 et $523A8).
     */
    public enum SoundEvent {
        /** d0=1 : ambiance, joue en continu selon la distance ($524A4) ; objets 0xD80+ (action 21). */
        AMBIENT,
        /** d0=2 : ramassage d'un objet ($53AA8) ; choix d'une arme, sur sa fiche 0x100+64n ($4FD26). */
        PICKUP,
        /** d0=3 : objet touche sans etre detruit ($57934) ; fin de vol d'un projectile ($57810). */
        HIT,
        /** d0=4 : ouverture d'une porte ($54EC8) ; arme vide ($53D40) ; ennemi ($58078). */
        OPEN,
        /** d0=5 : fermeture d'une porte ($5485C) ; depart d'un projectile ($53CF2, $5898C) ; cri d'un ennemi qui attaque ($57D68). */
        CLOSE,
        /** d0=6 : destruction ($578FC, $57B12) ; rechargement d'une arme, sur sa fiche ($53D80). */
        DESTROY
    }

    /** Depart d'un projectile, sur l'image du projectile. */
    public static final SoundEvent LAUNCH = SoundEvent.CLOSE;
    /** Cri d'un ennemi qui passe a l'attaque. */
    public static final SoundEvent CRY = SoundEvent.CLOSE;
    /** Arme vide, sur la fiche de l'arme. */
    public static final SoundEvent EMPTY = SoundEvent.OPEN;
    /** Rechargement (chargeur +8 epuise), sur la fiche de l'arme. */
    public static final SoundEvent RELOAD = SoundEvent.DESTROY;
    /** Choix d'une arme, sur la fiche de l'arme. */
    public static final SoundEvent SELECT = SoundEvent.PICKUP;

    public static final int SOUND_TABLES = 0xDA0;
    /** Tables de sons de LevelNN.Explode (entrees 0x800 a 0x805). */
    public static final int EXPLODE_SOUND_TABLES = 0x800;

    /** Son joue par l'objet {@code number} lors de l'evenement, 0 si aucun. */
    public int sound(SoundEvent event, int number) {
        // Objects : tables en 0xDA0 ; Explode : en 0x800, un octet par image de projectile
        int base = file.tableEntries() >= SOUND_TABLES + SoundEvent.values().length ? SOUND_TABLES : EXPLODE_SOUND_TABLES;
        int entry = base + event.ordinal();
        if (entry >= file.tableEntries() || number < 0 || number >= file.tableEntries()) {
            return 0;
        }
        int o = file.pointer(entry);
        if (o == -1 || o + number >= data.length) {
            return 0;
        }
        return data[o + number] & 0xFF;
    }

    /** Taille de la fiche d'un ennemi, avant sa premiere image ($5EA0A : lea -$6C). */
    public static final int ENEMY_DESCRIPTOR = 0x6C;

    /**
     * Fiche d'un ennemi (108 octets avant sa premiere image, entrees 0x900 + 64 k). Ses 46
     * premiers octets ont la structure d'une fiche d'objet : numero en +0x08, resistance
     * en +0x16 (soldat 245, robot 180, ouvrier 170), sequence de mort en +0x18 / +0x1A
     * (images 56 a 63 du bloc). Les 62 octets suivants ne sont pas encore identifies ;
     * {@code raw} les donne tels quels (WORD +0x40 : 20 / 30 / 40 pour le soldat, le robot
     * et l'ouvrier a la hache, peut-etre les degats).
     */
    public record EnemyType(int number, int strength, int deathFirst, int deathLast, byte[] raw) {

        /** WORD de la fiche a l'offset donne (pour les champs non encore nommes). */
        public int word(int offset) {
            return (raw[offset] & 0xFF) << 8 | (raw[offset + 1] & 0xFF);
        }
    }

    public EnemyType enemyType(int base) {
        if (base < 0x900 || base >= 0xD00 || (base - 0x900) % ENEMY_FRAMES != 0 || !exists(base)) {
            throw new IllegalArgumentException(file.name() + " : ennemi 0x" + Integer.toHexString(base));
        }
        int o = file.pointer(base) - ENEMY_DESCRIPTOR;
        Bytes.require(data, o, ENEMY_DESCRIPTOR, file.name() + " fiche d'ennemi 0x" + Integer.toHexString(base));
        byte[] raw = java.util.Arrays.copyOfRange(data, o, o + ENEMY_DESCRIPTOR);
        return new EnemyType(Bytes.u16(data, o + 0x08), Bytes.u16(data, o + 0x16), Bytes.u16(data, o + 0x18),
                Bytes.u16(data, o + 0x1A), raw);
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
