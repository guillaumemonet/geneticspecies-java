package fov.gs.data;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fichier {@code LevelNN.Map} : plan du niveau, objets places, palette.
 *
 * <p>Table de 0x508 pointeurs (voir {@link GsFile}). Le jeu copie les huit premiers dans
 * des variables globales ($5B282) :
 * <pre>
 *  [0] grille des murs : 256 x 128 mots (une rangee = 0x100 mots ; le code avance de
 *      +-1 pour la cellule voisine, de +-0x100 pour la rangee voisine, $54C88)
 *  [1] en-tete du niveau ; en +0x22, six paires de chiffres ASCII = niveau dont on
 *      emprunte Alpha, Explode, Floors, Objects, Samples, Walls ($5B2AA)
 *  [2] objets places : [rangee][colonne][WORD type], plus 4 octets de parametres si le
 *      type est dans la plage 0x0Dxx ; fin = FFFF
 *  [3] palette, 256 x 0RGB
 *  [4] ennemis : WORD nombre, puis par ennemi WORD type (0x900 + 64 k, premiere image
 *      de l'ennemi dans Objects), WORD cellule (rangee << 8 | colonne), WORD angle
 *  [5] seconde grille 256 x 128 mots : numero de zone de chaque case ($57B94)
 *  [7] matrice des prochains sauts du graphe de deplacement des ennemis : octet
 *      [destination * pas + noeud courant] = noeud suivant (0 = aucun) ($58620)
 *  [8 + n] noeud n du graphe (1 a nombre de noeuds) : WORD case ($56492)
 *  [0x108 + z] noeuds de la zone z, octets termines par 0 ($56496)
 *  [6] : non identifie
 * </pre>
 * L'en-tete donne en +0x64 le nombre de noeuds et en +0x66 le pas de la matrice ($5E438).
 *
 * L'en-tete du niveau commence par des enregistrements (angle, x * 64, z * 64) ; le
 * premier est le depart du joueur (il tombe sur une case libre dans les 19 niveaux).
 * Les angles comptent {@link #FULL_TURN} unites par tour ; les ennemis n'utilisent que
 * 0, 384, 768 et 1152.
 *
 * Mot de la grille des murs, d'apres les donnees (les 19 niveaux) :
 * <pre>
 *  bit 15        cellule pleine ; ses faces tournees vers une case ouverte sont des murs
 *  bit  9 (0200) sens inconnu (present sur une partie des murs et des cases ouvertes ;
 *                n'indique PAS si un mur est visible : 105 murs du niveau 01 ne l'ont pas)
 *  bit 11 (0800) case bloquee : marge de collision le long des murs ; le code pose ce
 *                bit autour des gros objets ($54D00)
 *  octet bas     sur un mur : numero de bande de LevelNN.Walls (0-255) ; les bandes se
 *                suivent le long d'un mur, une texture de 128 colonnes couvre 4 cellules
 * </pre>
 */
public final class LevelMap {

    public static final int WIDTH = 256;
    public static final int HEIGHT = 128;
    public static final int PALETTE_POINTER = 3;
    public static final int FULL_TURN = 1536;
    /** Unites de position par cellule. */
    public static final int CELL_UNITS = 64;
    private static final int WALL_GRID = 0;
    private static final int HEADER = 1;
    private static final int PLACEMENTS = 2;
    private static final int ENEMIES = 4;
    private static final int HOPS = 7;
    private static final int NODES = 8;
    private static final int ZONE_NODES = 0x108;
    private static final int AUX_GRID = 5;
    private static final int BORROW_OFFSET = 0x22;

    /** Types de fichiers qu'un niveau peut emprunter a un autre, dans l'ordre de l'en-tete. */
    public enum Borrowed { ALPHA, EXPLODE, FLOORS, OBJECTS, SAMPLES, WALLS }

    /**
     * Objet place sur la carte. {@code type} &lt; 0x100 : objet decrit dans Objects ;
     * 0x0Dxx : objet special, avec {@code params} (4 octets), sinon {@code params} = -1.
     */
    public record Placement(int row, int column, int type, int params) {

        /**
         * Objet 0x0Dxx pose a plat (porte, grille...). Parametres, verifies sur les 19
         * niveaux en mesurant le passage libre autour de chaque porte :
         * <pre>
         *  octet 0 = 1 : panneau le long de Z (couloir oriente selon X), depuis la case du haut
         *  octet 1 = 1 : panneau le long de X (couloir oriente selon Z), depuis la case de gauche
         *  octet 3     : largeur en cases (4 le plus souvent ; la largeur du passage dans 1057 cas)
         * </pre>
         * Les deux premiers octets nuls (rare, surtout la grille 0xD1F) : sens non etabli.
         */
        public boolean isPanel() {
            return (type >> 8) == 0x0D && params != -1;
        }

        public boolean panelAlongX() {
            return isPanel() && (params >> 16 & 0xFF) == 1;
        }

        public boolean panelAlongZ() {
            return isPanel() && (params >>> 24) == 1;
        }

        public int panelWidth() {
            return params & 0xFF;
        }
    }

    /** Ennemi au depart : premiere image dans Objects, cellule, angle (unites de {@link #FULL_TURN}). */
    public record Enemy(int type, int row, int column, int angle) {
    }

    /** Position en unites de {@link #CELL_UNITS} par cellule, angle en unites de {@link #FULL_TURN}. */
    public record Start(int x, int z, int angle) {
    }

    private final GsFile file;
    private final byte[] data;

    public LevelMap(GsFile file) {
        this.file = file;
        this.data = file.payload();
        if (file.tableEntries() <= AUX_GRID) {
            throw new GsFormatException(file.name() + " : table de pointeurs trop courte");
        }
        Bytes.require(data, pointer(WALL_GRID), WIDTH * HEIGHT * 2, file.name() + " grille des murs");
        Bytes.require(data, auxBase(), WIDTH * HEIGHT * 2, file.name() + " seconde grille");
        Bytes.require(data, pointer(HEADER), 0x78, file.name() + " en-tete du niveau");
    }

    /**
     * Multiplicateur de resistance du joueur (en-tete +0x40, $5EA20) : la resistance du
     * corps incarne vaut sa force fois ce nombre (4 ou 8 selon le niveau).
     */
    public int playerToughness() {
        return Bytes.u16(data, pointer(HEADER) + 0x40);
    }

    /**
     * Sonde de transfert : degats de resistance et d'energie qu'elle inflige a une creature
     * qui n'est pas etourdie (en-tete +0x42 et +0x44, $50C82), et ticks de recharge entre
     * deux sondes (+0x46, $4F73C).
     */
    public int probeDamage() {
        return Bytes.u16(data, pointer(HEADER) + 0x42);
    }

    public int probeEnergyDamage() {
        return Bytes.u16(data, pointer(HEADER) + 0x44);
    }

    public int probeRecharge() {
        return Bytes.u16(data, pointer(HEADER) + 0x46);
    }

    /** Nombre de noeuds du graphe de deplacement des ennemis (en-tete +0x64). */
    public int nodeCount() {
        return Bytes.u16(data, pointer(HEADER) + 0x64);
    }

    /** Case (rangee << 8 | colonne) du noeud n (1 a {@link #nodeCount()}), -1 s'il manque. */
    public int nodeCell(int n) {
        int e = NODES + n;
        if (n < 1 || n > nodeCount() || e >= file.tableEntries() || file.pointer(e) == -1) {
            return -1;
        }
        return Bytes.u16(data, file.pointer(e));
    }

    /** Noeud suivant sur le chemin du noeud {@code current} vers {@code dest}, 0 s'il n'y en a pas. */
    public int nextHop(int dest, int current) {
        int stride = Bytes.u16(data, pointer(HEADER) + 0x66);
        int o = pointer(HOPS) + dest * stride + current;
        return o < data.length ? data[o] & 0xFF : 0;
    }

    /** Zone de la case (grille [5]). */
    public int zone(int x, int y) {
        return auxCell(x, y);
    }

    /** Noeuds de la zone {@code z} (liste [0x108 + z]). */
    public List<Integer> zoneNodes(int z) {
        int e = ZONE_NODES + z;
        if (z <= 0 || e >= file.tableEntries() || file.pointer(e) == -1) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        for (int o = file.pointer(e); o < data.length && data[o] != 0; o++) {
            out.add(data[o] & 0xFF);
        }
        return out;
    }

    private int pointer(int i) {
        int o = file.pointer(i);
        if (o == -1) {
            throw new GsFormatException(file.name() + " : pointeur " + i + " nul");
        }
        return o;
    }

    /** La seconde grille suit la premiere (le pointeur [5] la vise avec 2 octets de decalage). */
    private int auxBase() {
        return pointer(WALL_GRID) + WIDTH * HEIGHT * 2;
    }

    public Palette palette() {
        return Palette.read0rgb(data, pointer(PALETTE_POINTER));
    }

    /** Mot de la grille des murs ; {@code x} = colonne 0-255, {@code y} = rangee 0-127. */
    public int wallCell(int x, int y) {
        check(x, y);
        return Bytes.u16(data, pointer(WALL_GRID) + 2 * (y * WIDTH + x));
    }

    /** Numero de zone de la case (seconde grille ; nul sur les murs). */
    public int auxCell(int x, int y) {
        check(x, y);
        return Bytes.u16(data, auxBase() + 2 * (y * WIDTH + x));
    }

    public static boolean isSolid(int cell) {
        return (cell & 0x8000) != 0;
    }

    /** Vrai si la cellule (x, y) est pleine et touche au moins une case ouverte : un mur vu. */
    public boolean isVisibleWall(int x, int y) {
        if (!isSolid(wallCell(x, y))) {
            return false;
        }
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
        for (int[] d : dirs) {
            int nx = x + d[0];
            int ny = y + d[1];
            if (nx >= 0 && ny >= 0 && nx < WIDTH && ny < HEIGHT && !isSolid(wallCell(nx, ny))) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBlocked(int cell) {
        return (cell & 0x0800) != 0;
    }

    /**
     * Case ou peut se trouver le centre du joueur : ni pleine, ni dans la marge de
     * collision (bit 0800). Verifie : la case de depart est libre dans les 19 niveaux. Les
     * portes fermees ne sont pas dans la grille (sous une porte de 4 cases, le motif courant
     * est bloquee-libre-libre-bloquee) : le moteur les ajoute a l'execution.
     */
    public boolean isWalkable(int x, int y) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) {
            return false;
        }
        int c = wallCell(x, y);
        return !isSolid(c) && !isBlocked(c);
    }

    /** Bande de LevelNN.Walls d'un mur visible. */
    public static int wallStrip(int cell) {
        return cell & 0xFF;
    }

    /** Numero (deux chiffres) du niveau dont ce niveau prend le fichier donne. */
    public String borrowedLevel(Borrowed kind) {
        int o = pointer(HEADER) + BORROW_OFFSET + 2 * kind.ordinal();
        return new String(data, o, 2, StandardCharsets.US_ASCII);
    }

    /**
     * Periode d'animation du sol (WORD +0x54 de l'en-tete, lu en $5E3F8), en ticks du
     * minuteur du jeu ; 0 = sol fixe.
     */
    public int floorAnimationPeriod() {
        return Bytes.u16(data, pointer(HEADER) + 0x54);
    }

    /**
     * Corps du joueur au depart (WORD +0x48 de l'en-tete, $5E376) : le joueur incarne
     * l'ennemi dont les images commencent a {@code 0x900 + (n - 1) * 0x40} ; son arme est le
     * WORD +0x4E de la fiche de cet ennemi. Le jeu garde le corps d'un niveau a l'autre.
     */
    public int playerBody() {
        return 0x900 + (Bytes.u16(data, pointer(HEADER) + 0x48) - 1) * 0x40;
    }

    /** Periode d'animation du plafond (WORD +0x60, lu en $5E428) ; 0 = plafond fixe. */
    public int ceilingAnimationPeriod() {
        return Bytes.u16(data, pointer(HEADER) + 0x60);
    }

    /**
     * Variante de sol et de plafond de chaque case ouverte (index y * 256 + x), -1 pour les
     * cases pleines.
     *
     * <p>Dans le jeu, une case ouverte dont l'octet bas vaut 0x80 + e est un declencheur :
     * la traverser ($538DC, file d'evenements traitee en $54208) remplace une moitie du sol
     * et du plafond affiches par la variante {@code e >> 2} (entrees 4v de Floors pour le
     * sol, 16 + 4v pour le plafond) ; {@code e & 3} choisit la moitie. Les declencheurs vont
     * par lignes appariees (0x84 et 0x85 : les deux moitiees), qui separent les zones.
     *
     * <p>Le jeu n'affiche qu'un sol a la fois, celui de la derniere ligne franchie. En 3D on
     * attribue une variante a chaque case : celle des lignes qui bordent sa region ; entre
     * deux lignes de variantes differentes (sas), celle de la ligne la plus proche ; 0 sans
     * declencheur (le depart du joueur est en variante 0 dans les 19 niveaux).
     */
    public int[] floorVariants() {
        int n = WIDTH * HEIGHT;
        int[] cell = new int[n];
        for (int i = 0; i < n; i++) {
            cell[i] = wallCell(i % WIDTH, i / WIDTH);
        }
        int[] variant = new int[n];
        int[] dist = new int[n];
        java.util.Arrays.fill(variant, -1);
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        // propagation simultanee depuis toutes les lignes de declencheurs : chaque case
        // prend la variante de la ligne la plus proche par un chemin de cases ouvertes
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < n; i++) {
            if (!isSolid(cell[i]) && (cell[i] & 0x80) != 0) {
                variant[i] = (cell[i] & 0x0F) >> 2;
                dist[i] = 0;
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % WIDTH;
            int y = i / WIDTH;
            int[] nb = {x > 0 ? i - 1 : -1, x < WIDTH - 1 ? i + 1 : -1, y > 0 ? i - WIDTH : -1,
                y < HEIGHT - 1 ? i + WIDTH : -1};
            for (int j : nb) {
                if (j >= 0 && !isSolid(cell[j]) && dist[j] == Integer.MAX_VALUE) {
                    dist[j] = dist[i] + 1;
                    variant[j] = variant[i];
                    queue.add(j);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            if (!isSolid(cell[i]) && variant[i] < 0) {
                variant[i] = 0;   // region sans declencheur
            }
        }
        return variant;
    }

    /** Nombre d'entrees de la table d'assombrissement ($5E650 : DBRA #$56FF). */
    public static final int SHADE_STEPS = 0x5700;

    /**
     * Niveau d'assombrissement (0 = intact, 255 = noir) pour chaque distance, en unites
     * de position ({@link #CELL_UNITS} par case), calcule comme le jeu au chargement
     * ($5E626) a partir de trois valeurs de l'en-tete du niveau : LONG +0x18 (pente),
     * LONG +0x1C (courbure), WORD +0x20 (niveau de depart). Le niveau L designe la rangee L
     * de la table LevelNN.Alpha d'entree {@link #shadeTable()}, qui multiplie chaque
     * couleur par (1 - L/255).
     */
    public int[] shadeLevels() {
        return shadeLevels(Bytes.s32(data, pointer(HEADER) + 0x18));
    }

    /** Premier parametre de la courbe (en-tete +0x18) ; les scripts le changent (actions 25 et 26, $51FF0). */
    public int shadeStart() {
        return Bytes.s32(data, pointer(HEADER) + 0x18);
    }

    /** Courbe d'assombrissement avec un premier parametre {@code d0} donne (lumieres d'un script). */
    public int[] shadeLevels(int d0) {
        int h = pointer(HEADER);
        int d1 = Bytes.s32(data, h + 0x1C);
        int d2 = (short) Bytes.u16(data, h + 0x20);        // ext.l
        if (d0 < 0) {
            d2 = (d2 & 0xFFFFFF00) | (~d2 & 0xFF);          // not.b
        }
        d2 = (d2 << 16) | (d2 >>> 16);                      // swap
        int d4 = 0;
        int[] out = new int[SHADE_STEPS];
        for (int i = 0; i < SHADE_STEPS; i++) {
            int d5 = d0 + (short) (d4 >>> 16);              // move.l d0,d5 ; ext du mot haut de d4
            d2 += d5;
            d4 += d1;
            int d6 = (short) (d2 >>> 16);                   // swap d6 ; mot signe
            if (d6 > 0xFF) {
                d6 = 0xFF;
            }
            if (d6 < 0) {
                d6 = 0;
            }
            out[i] = d6 & 0xFF;
        }
        return out;
    }

    /** Entree de LevelNN.Alpha retenue pour l'element choisi des menus (WORD +0x3A, $5659C). */
    public int menuHighlightTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x3A);
    }

    /**
     * Sol reflechissant (WORD +0x56 non nul, niveau 12 seulement) : le jeu choisit alors une
     * autre routine de murs ($5E4C0 -> $5D638) qui recopie chaque colonne de mur, retournee,
     * sur le sol au-dessous, melangee par la table 15 de LevelNN.Alpha ($5D6xx).
     */
    public boolean reflectiveFloor() {
        return Bytes.u16(data, pointer(HEADER) + 0x56) != 0;
    }

    /** Entree de LevelNN.Alpha du plan portable (WORD +0x30, $52B2C via $56588). */
    public int mapTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x30);
    }

    /** Entree de LevelNN.Alpha du fond des menus (WORD +0x32, $5AD2A via $5658C). */
    public int menuBackdropTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x32);
    }

    /** Entree de LevelNN.Alpha des rectangles de l'ecran d'ascenseur (WORD +0x34, $5BD54 via $56590). */
    public int liftScreenTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x34);
    }

    /**
     * Entree de LevelNN.Alpha qui colore les fiches d'objets et de creatures affichees par
     * le jeu (WORD +0x3C, $4F930 via $565A0).
     */
    public int infoTextTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x3C);
    }

    /** Entree de LevelNN.Alpha qui sert de table d'assombrissement (WORD +0x36). */
    public int shadeTable() {
        return Bytes.u16(data, pointer(HEADER) + 0x36);
    }

    /**
     * Son joue quand on actionne un interrupteur : octet +0x6E de l'en-tete, lu en $52E3A
     * (254 dans les 19 niveaux ; les octets +0x6C a +0x77 sont des sons communs).
     */
    public int switchSound() {
        return Bytes.u8(data, pointer(HEADER) + 0x6E);
    }

    /** Sons communs de l'en-tete, copies en $5651E-$5652B et joues sans position ($52428). */
    public enum CommonSound {
        /** +0x71 : trace d'un ecran de menu ($5A4A8). */
        MENU(0x71),
        /** +0x6C : ouverture des menus ($52C50). */
        MENU_OPEN(0x6C),
        /** +0x6F : deplacement du curseur des menus ($5A724). */
        MENU_MOVE(0x6F),
        /** +0x70 : element valide ($5A76C). */
        MENU_SELECT(0x70),
        /** +0x72 : fermeture des menus ($52C96). */
        MENU_CLOSE(0x72),
        /** +0x77 : pause ($4F9D6). */
        PAUSE(0x77),
        /** +0x78 : fin de la pause ($4FA76). */
        RESUME(0x78),
        /** +0x6F : changement d'etage sur l'ecran d'ascenseur ($5BCC0). */
        LIFT(0x6F),
        /** +0x74 : lancement de la sonde ($50BA6). */
        PROBE_LAUNCH(0x74),
        /** +0x75 : prise d'un corps ($50C7C). */
        TAKEOVER(0x75),
        /** +0x76 : retour de la sonde sans prise ($50CA8). */
        PROBE_RETURN(0x76);

        final int offset;

        CommonSound(int offset) {
            this.offset = offset;
        }
    }

    public int commonSound(CommonSound s) {
        return Bytes.u8(data, pointer(HEADER) + s.offset);
    }

    public Start playerStart() {
        return arrivals().get(0);
    }

    /**
     * Points d'arrivee des ascenseurs du niveau : les quatre premiers enregistrements de
     * l'en-tete, (angle, x * 64, z * 64), FFFF = absent. L'index est celui de l'ascenseur
     * dans les listes de destinations ({@link StageFile}) ; le jeu le lit en $5E6EA. Le
     * premier est le depart du joueur.
     */
    public List<Start> arrivals() {
        int o = pointer(HEADER);
        List<Start> out = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int r = o + 6 * i;
            int x = Bytes.u16(data, r + 2);
            int z = Bytes.u16(data, r + 4);
            if (x == 0xFFFF || z == 0xFFFF) {
                break;
            }
            out.add(new Start(x, z, Bytes.u16(data, r)));
        }
        return Collections.unmodifiableList(out);
    }

    public List<Enemy> enemies() {
        int o = pointer(ENEMIES);
        Bytes.require(data, o, 2, file.name() + " ennemis");
        int n = Bytes.u16(data, o);
        Bytes.require(data, o + 2, 6 * n, file.name() + " ennemis");
        List<Enemy> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int r = o + 2 + 6 * i;
            int cell = Bytes.u16(data, r + 2);
            out.add(new Enemy(Bytes.u16(data, r), cell >> 8, cell & 0xFF, Bytes.u16(data, r + 4)));
        }
        return Collections.unmodifiableList(out);
    }

    public List<Placement> placements() {
        List<Placement> out = new ArrayList<>();
        int o = pointer(PLACEMENTS);
        while (true) {
            Bytes.require(data, o, 2, file.name() + " liste des objets");
            if (Bytes.u16(data, o) == 0xFFFF) {
                break;
            }
            Bytes.require(data, o, 4, file.name() + " liste des objets");
            int row = Bytes.u8(data, o);
            int col = Bytes.u8(data, o + 1);
            int type = Bytes.u16(data, o + 2);
            o += 4;
            int params = -1;
            if ((type >> 8) == 0x0D) {
                Bytes.require(data, o, 4, file.name() + " liste des objets");
                params = Bytes.s32(data, o);
                o += 4;
            }
            if (row >= HEIGHT) {
                throw new GsFormatException(file.name() + " : objet en rangee " + row);
            }
            out.add(new Placement(row, col, type, params));
        }
        return Collections.unmodifiableList(out);
    }

    private static void check(int x, int y) {
        if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) {
            throw new IndexOutOfBoundsException("cellule " + x + "," + y);
        }
    }
}
