package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Armes vues en main, rangees dans les fichiers {@code WinsizNNN} (une version mise a
 * l'echelle par largeur de fenetre ; en-tete « Genetic_Species.WinSize 320*250 »).
 *
 * <p>Entree 0 : 32 fiches de 4 LONG, une par objet d'inventaire (objet {@code 0xE0 + n}
 * de LevelNN.Objects), decalages des images comptes depuis l'entree + 0x800, FFFFFFFF =
 * pas d'image (le jeu les reloge en $5C8E6 dans la table $565D8). Les images 0 et 1 sont
 * l'arme au repos, 2 et 3 le tir ; le jeu choisit l'image avec les 2 bits bas de l'octet
 * +0x0C de la fiche d'arme ($4FC08).
 *
 * <p>Une image n'est pas une image : c'est un <em>sprite compile</em>. WORD hauteur, WORD
 * decalage du code (compte depuis la fin de ces deux mots), puis les pixels, puis du code
 * 68000 que le jeu appelle par {@code jsr} avec a0 sur les pixels, a1 sur le coin haut
 * gauche de la vue et d7 = nombre de lignes a tracer ($4FC70). Ce code n'emploie que
 * {@code move.b/w/l (a0)+,d16(a1)}, {@code movem.l (a0)+,regs}, {@code movem.l regs,d16(a1)},
 * {@code lea d16(a1),a1}, {@code dbra d7} et {@code rts} : il est execute ici par un petit
 * interpreteur limite a ces instructions, qui recopie les pixels dans une image de la
 * taille de la vue. Un pixel non ecrit est transparent.
 *
 * <p>Entree 11 : 32 fiches d'armes de 64 octets, une par objet d'inventaire (copiees en
 * $63100, table $566D8), voir {@link Weapon}.
 */
public final class HandWeapons {

    public static final int ITEMS = 32;
    public static final int FRAMES = 4;
    /** Premier objet d'inventaire dans LevelNN.Objects : l'objet n est l'objet 0xE0 + n. */
    public static final int FIRST_ITEM_OBJECT = 0xE0;
    private static final int FRAME_BASE = 0x800;
    private static final int WEAPON_TABLE = 11;
    private static final int WEAPON_RECORD = 64;
    private static final Pattern SIZE = Pattern.compile("WinSize (\\d+)\\*(\\d+)");
    private static final int MAX_STEPS = 1_000_000;

    /**
     * Fiche d'arme (entree 11), lue dans le code de tir ($53ABC) et d'impact ($577F6) :
     * <pre>
     * +0x00 degats d'un projectile qui touche (retires a la resistance de la cible)
     * +0x02 delai entre deux tirs (ticks a 50 Hz)        +0x04 munitions
     * +0x08 coups par chargeur (0 = sans), +0x26 delai de rechargement
     * +0x0A angle de depart du projectile (0x600 par tour : arme tenue a droite si positif)
     * +0x0E vitesse du projectile, +0x12 duree de vie (en sous-pas)
     * +0x11 periode des images de la trainee, +0x14 trainee tant que la duree restante est
     * en dessous, +0x16 non nul : le projectile s'eteint sans exploser au bout de sa course
     * +0x18 degats d'energie   +0x1F rayon du bruit de l'impact
     * +0x28 objet consomme quand les munitions s'epuisent  +0x2A munitions illimitees
     * </pre>
     * Les codes de triche du jeu mettent +0x00 a 0x3FFF et +0x04 a 0x7CFF ($600AC).
     */
    public record Weapon(int item, int damage, int delay, int ammo, int magazine, int reload, int speed,
            int lifetime, int energyDamage, boolean consumable, boolean unlimited, int angle, int trailPeriod,
            int trailLimit, boolean fizzles, int noise) {

        /** Longueur d'un sous-pas en cases : 128 unites de vitesse = 1 case ($57618). */
        public static final float CELLS_PER_SPEED = 1f / 128f;

        /**
         * Portee en cases du projectile : la vitesse d'un tick est decoupee en sous-pas de
         * 128 au plus, 128 = 1 case (table de sinus $144F8 d'amplitude 0x7FFF, 64 unites par
         * case) ; la duree (+0x12) compte les sous-pas. A vitesse nulle (mine), il reste sur
         * place. Le tir du joueur part en plus a 90 unites devant lui.
         */
        public float range() {
            return (float) speed / substeps() * CELLS_PER_SPEED * lifetime;
        }

        /** Sous-pas par tick de 1/50 s ($5777A : vitesse decomptee par 128). */
        public int substeps() {
            return Math.max(1, (speed + 127) / 128);
        }

        /** Delai entre deux tirs en secondes. */
        public float delaySeconds() {
            return delay / 50f;
        }
    }

    /** Fiche de l'arme {@code item} ; null pour un objet sans fiche (carte, objet vide). */
    public Weapon weapon(int item) {
        if (item < 0 || item >= ITEMS) {
            return null;
        }
        int damage = weaponWord(item, 0x00);
        int delay = weaponWord(item, 0x02);
        if (damage == 0 && delay == 0) {
            return null;
        }
        return new Weapon(item, damage, delay, weaponWord(item, 0x04), weaponWord(item, 0x08),
                weaponWord(item, 0x26), weaponWord(item, 0x0E), weaponWord(item, 0x12), weaponWord(item, 0x18),
                weaponWord(item, 0x28) != 0, weaponWord(item, 0x2A) != 0, (short) weaponWord(item, 0x0A),
                weaponWord(item, 0x10) & 0xFF, (short) weaponWord(item, 0x14), weaponWord(item, 0x16) != 0,
                weaponWord(item, 0x1E) & 0xFF);
    }

    /** Image d'arme : pixels recadres et leur position dans la vue (coin haut gauche). */
    public record Frame(IndexedImage image, boolean[] opaque, int left, int top) {
    }

    private final GsFile file;
    private final byte[] data;
    private final int viewWidth;
    private final int viewHeight;

    public HandWeapons(GsFile file) {
        this.file = file;
        this.data = file.payload();
        Matcher m = SIZE.matcher(file.name());
        if (!m.find()) {
            throw new GsFormatException(file.name() + " : taille de vue attendue (WinSize L*H)");
        }
        viewWidth = Integer.parseInt(m.group(1));
        viewHeight = Integer.parseInt(m.group(2));
    }

    /** Version de la plus grande fenetre presente (Winsiz320 de preference) ; null sinon. */
    public static HandWeapons read(Path dataDir) throws IOException {
        for (int w = 320; w >= 128; w -= 32) {
            Path p = dataDir.resolve("Winsiz" + w);
            if (Files.exists(p)) {
                return new HandWeapons(GsFile.read(p));
            }
        }
        return null;
    }

    public int viewWidth() {
        return viewWidth;
    }

    public int viewHeight() {
        return viewHeight;
    }

    /** Vrai si l'objet d'inventaire a une image en main. */
    public boolean has(int item, int frame) {
        return offset(item, frame) >= 0;
    }

    private int offset(int item, int frame) {
        if (item < 0 || item >= ITEMS || frame < 0 || frame >= FRAMES) {
            return -1;
        }
        int base = file.pointer(0);
        int raw = Bytes.s32(data, base + (item * FRAMES + frame) * 4);
        return raw == -1 ? -1 : base + FRAME_BASE + raw;
    }

    private static final int BOB_TABLE = 3;
    public static final int BOB_STATES = 3;
    public static final int BOB_PHASES = 64;

    /**
     * Decalage de l'arme pendant la marche (entree 3, lue en $547B6) : le jeu retire ce mot
     * de l'adresse du coin de la vue avant de dessiner l'arme ($4FC30), soit {x, y} en
     * pixels de la vue (y vers le bas). Etat 0 au repos : l'arme est deja un peu plus bas.
     * {0, 0} si le fichier n'a pas cette table.
     */
    public int[] bobOffset(int state, int phase) {
        if (state < 0 || state >= BOB_STATES || file.tableEntries() <= BOB_TABLE) {
            return new int[2];
        }
        int base = file.pointer(BOB_TABLE);
        int o = base + (state * BOB_PHASES + (phase & BOB_PHASES - 1)) * 2;
        if (base < 0 || o + 2 > data.length) {
            return new int[2];
        }
        int bytes = -(short) Bytes.u16(data, o);
        int dy = Math.floorDiv(bytes + viewWidth / 2, viewWidth);
        return new int[]{bytes - dy * viewWidth, dy};
    }

    /** WORD {@code offset} de la fiche d'arme {@code item} (entree 11). */
    public int weaponWord(int item, int offset) {
        return Bytes.u16(data, file.pointer(WEAPON_TABLE) + item * WEAPON_RECORD + offset);
    }

    /** Image {@code frame} (0-3) de l'objet {@code item} en main ; null s'il n'y en a pas. */
    public Frame frame(int item, int frame) {
        int o = offset(item, frame);
        if (o < 0) {
            return null;
        }
        String what = file.name() + " arme " + item + " image " + frame;
        Bytes.require(data, o, 4, what);
        int codeOffset = Bytes.u16(data, o + 2);
        byte[] view = new byte[viewWidth * viewHeight];
        boolean[] set = new boolean[view.length];
        run(o + 4 + codeOffset, o + 4, view, set, what);

        int minX = viewWidth;
        int minY = viewHeight;
        int maxX = -1;
        int maxY = -1;
        for (int i = 0; i < set.length; i++) {
            if (set[i]) {
                int x = i % viewWidth;
                int y = i / viewWidth;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        if (maxX < 0) {
            return null;
        }
        int w = maxX - minX + 1;
        int h = maxY - minY + 1;
        byte[] px = new byte[w * h];
        boolean[] opaque = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int s = (minY + y) * viewWidth + minX + x;
                px[y * w + x] = view[s];
                opaque[y * w + x] = set[s];
            }
        }
        return new Frame(new IndexedImage(w, h, px), opaque, minX, minY);
    }

    /** Execute le sprite compile : a0 = pixels, a1 = coin de la vue, toutes les lignes. */
    private void run(int pc, int a0, byte[] view, boolean[] set, String what) {
        int a1 = 0;
        int d7 = Integer.MAX_VALUE;
        int[] regs = new int[16];
        for (int steps = 0; steps < MAX_STEPS; steps++) {
            Bytes.require(data, pc, 2, what);
            int op = Bytes.u16(data, pc);
            switch (op) {
                case 0x4E75 -> {                                    // rts
                    return;
                }
                case 0x51CF -> {                                    // dbra d7,cible
                    d7--;
                    pc = d7 != -1 ? pc + 2 + (short) Bytes.u16(data, pc + 2) : pc + 4;
                }
                case 0x1358, 0x3358, 0x2358 -> {                    // move.b/w/l (a0)+,d16(a1)
                    int n = op == 0x1358 ? 1 : op == 0x3358 ? 2 : 4;
                    int at = a1 + (short) Bytes.u16(data, pc + 2);
                    Bytes.require(data, a0, n, what);
                    for (int k = 0; k < n; k++) {
                        put(view, set, at + k, data[a0 + k], what);
                    }
                    a0 += n;
                    pc += 4;
                }
                case 0x4CD8 -> {                                    // movem.l (a0)+,regs
                    int mask = Bytes.u16(data, pc + 2);
                    for (int r = 0; r < 16; r++) {
                        if ((mask & 1 << r) != 0) {
                            Bytes.require(data, a0, 4, what);
                            regs[r] = Bytes.s32(data, a0);
                            a0 += 4;
                        }
                    }
                    pc += 4;
                }
                case 0x48E9 -> {                                    // movem.l regs,d16(a1)
                    int mask = Bytes.u16(data, pc + 2);
                    int at = a1 + (short) Bytes.u16(data, pc + 4);
                    for (int r = 0; r < 16; r++) {
                        if ((mask & 1 << r) != 0) {
                            for (int k = 0; k < 4; k++) {
                                put(view, set, at + k, (byte) (regs[r] >>> (24 - 8 * k)), what);
                            }
                            at += 4;
                        }
                    }
                    pc += 6;
                }
                case 0x43E9 -> {                                    // lea d16(a1),a1
                    a1 += (short) Bytes.u16(data, pc + 2);
                    pc += 4;
                }
                default -> throw new GsFormatException(what + " : instruction 0x" + Integer.toHexString(op)
                        + " inattendue a 0x" + Integer.toHexString(pc));
            }
        }
        throw new GsFormatException(what + " : code sans fin");
    }

    private static void put(byte[] view, boolean[] set, int at, byte value, String what) {
        if (at < 0 || at >= view.length) {
            throw new GsFormatException(what + " : pixel hors de la vue (" + at + ")");
        }
        view[at] = value;
        set[at] = true;
    }
}
