package fov.gs.data;

/**
 * Fichier {@code LevelNN.Alpha} : tables de melange 256 x 256 pour les images
 * translucides (halos, explosions).
 *
 * <p>Table de 16 pointeurs (voir {@link GsFile}), dont 13 non nuls, chacun vers une table
 * de 65536 octets : {@code T[s * 256 + d]} = index de palette obtenu en dessinant le pixel
 * {@code s} d'un sprite sur le pixel {@code d} du decor. La table 0 laisse le decor
 * intact (T[0][d] = d).
 *
 * <p>Le dernier octet de l'en-tete d'une image de sprite ({@link ObjectFrames.Frame#flags()})
 * designe l'entree a utiliser : avec l'entree 8, les pixels bleus du halo d'une lampe
 * (index 128 a 143) eclaircissent le decor vers le blanc, comme dans le jeu.
 *
 * <p>Un GPU ne sait pas appliquer une table arbitraire ; {@link #fit} en donne
 * l'equivalent lineaire le plus proche : T[s][d] ~ P + (1 - alpha) * d, ou P est la
 * couleur prémultipliée (alpha * C). Beaucoup de tables (feu, explosions) sont presque
 * additives : alpha ~ 0 et P garde toute la teinte ; il faut donc melanger en alpha
 * prémultiplié et ne pas rediviser P par alpha, sous peine d'ecreter la couleur (le feu
 * orange devenait olive).
 */
public final class AlphaTables {

    public static final int ENTRIES = 16;
    public static final int TABLE = 256 * 256;

    /**
     * Equivalent d'un index de sprite : couleur prémultipliée {@code premultiplied}
     * (0xRRGGBB, P), opacite 0-255 (alpha), et couleur droite {@code rgb} = P / alpha
     * ecretee, pour les usages sans alpha prémultiplié.
     */
    public record Blend(int rgb, int alpha, int premultiplied) {

        /**
         * Version alpha droit pour une image PNG : opacite relevee au besoin pour que la
         * couleur tienne sans ecretage ; posee sur du noir, elle redonne exactement P.
         */
        public int straightArgb() {
            int max = Math.max(premultiplied >> 16 & 0xFF, Math.max(premultiplied >> 8 & 0xFF, premultiplied & 0xFF));
            int a = Math.max(alpha, max);
            if (a == 0) {
                return 0;
            }
            int out = a << 24;
            for (int sh = 16; sh >= 0; sh -= 8) {
                out |= Math.min(255, Math.round((premultiplied >> sh & 0xFF) * 255f / a)) << sh;
            }
            return out;
        }
    }

    private final GsFile file;
    private final byte[] data;

    public AlphaTables(GsFile file) {
        this.file = file;
        this.data = file.payload();
        if (file.tableEntries() != ENTRIES) {
            throw new GsFormatException(file.name() + " : " + file.tableEntries() + " entrees, 16 attendues");
        }
        for (int i = 0; i < ENTRIES; i++) {
            int o = file.pointer(i);
            if (o != -1) {
                Bytes.require(data, o, TABLE, file.name() + " table " + i);
            }
        }
    }

    private TrueColorTables trueColor;

    /** Tables 24 bits du jeu : {@link #fit} et {@link #shadeRgb} les preferent quand elles sont la. */
    public void setTrueColor(TrueColorTables t) {
        this.trueColor = t;
    }

    /** Vrai si les tables 24 bits du jeu sont utilisees. */
    public boolean hasTrueColor() {
        return trueColor != null;
    }

    /** Tables 24 bits [sprites, ombrage] de l'entree, d'apres sa signature ; null sans fichier 24 bits. */
    private int[] trueTables(int entry) {
        if (trueColor == null || !exists(entry)) {
            return null;
        }
        int[] r = TrueColorTables.pairFor(apply(entry, 0x7F, 0x7F), apply(entry, 0x7F, 0x80));
        return r == null || !trueColor.exists(r[0]) ? null : r;
    }

    /**
     * Couleur 24 bits d'une paire d'index (hi, lo) lue dans la table d'ombrage 24 bits associee
     * a l'entree (forme « paire » du mode 24 bits : RGB = T24[hi][lo], ecran de mort $504F4) ;
     * -1 sans fichier 24 bits.
     */
    public int pairRgb(int entry, int hi, int lo) {
        int[] t = trueTables(entry);
        if (t == null || !trueColor.exists(t[1])) {
            return -1;
        }
        return trueColor.rgb(t[1], hi, lo);
    }

    /**
     * Couleur d'un pixel d'index {@code index} assombri au niveau {@code level} par l'entree
     * {@code entry} (table d'ombrage) : table 24 bits du jeu si possible, sinon la palette.
     */
    public int shadeRgb(int entry, int level, int index, Palette pal) {
        int[] t = trueTables(entry);
        if (t != null && trueColor.exists(t[1])) {
            return trueColor.rgb(t[1], level, index);
        }
        return pal.rgb(apply(entry, level, index));
    }

    /** Copie de la table {@code entry} (T[s * 256 + d]) ; null si elle manque. */
    public byte[] copyTable(int entry) {
        if (!exists(entry)) {
            return null;
        }
        int o = file.pointer(entry);
        return java.util.Arrays.copyOfRange(data, o, o + TABLE);
    }

    public boolean exists(int entry) {
        return entry >= 0 && entry < ENTRIES && file.pointer(entry) != -1;
    }

    /** Resultat de la table {@code entry} pour le pixel de sprite {@code s} sur le decor {@code d}. */
    public int apply(int entry, int s, int d) {
        return data[file.pointer(entry) + s * 256 + d] & 0xFF;
    }

    /**
     * Equivalent lineaire de la ligne {@code s} de la table : regression de T[s][d] sur d,
     * avec une pente commune aux trois canaux (1 - alpha) et un terme constant par canal
     * (alpha * C).
     */
    public Blend fit(int entry, int s, Palette pal) {
        int[] t = trueTables(entry);
        if (t != null && linearTrue(t[0])) {
            return fitTrue(t[0], s);
        }
        int base = file.pointer(entry) + s * 256;
        double[] md = new double[3];
        double[] mt = new double[3];
        for (int d = 0; d < 256; d++) {
            int cd = pal.rgb(d);
            int ct = pal.rgb(data[base + d] & 0xFF);
            for (int ch = 0; ch < 3; ch++) {
                md[ch] += channel(cd, ch);
                mt[ch] += channel(ct, ch);
            }
        }
        for (int ch = 0; ch < 3; ch++) {
            md[ch] /= 256;
            mt[ch] /= 256;
        }
        double cov = 0;
        double var = 0;
        for (int d = 0; d < 256; d++) {
            int cd = pal.rgb(d);
            int ct = pal.rgb(data[base + d] & 0xFF);
            for (int ch = 0; ch < 3; ch++) {
                double x = channel(cd, ch) - md[ch];
                cov += x * (channel(ct, ch) - mt[ch]);
                var += x * x;
            }
        }
        double beta = var == 0 ? 0 : Math.max(0, Math.min(1, cov / var));
        double alpha = 1 - beta;
        int rgb = 0;
        int pre = 0;
        for (int ch = 0; ch < 3; ch++) {
            double p = Math.max(0, Math.min(255, mt[ch] - beta * md[ch]));
            pre = pre << 8 | (int) Math.round(p);
            double c = alpha < 1e-3 ? 0 : p / alpha;
            rgb = rgb << 8 | (int) Math.round(Math.min(255, c));
        }
        return new Blend(rgb, (int) Math.round(alpha * 255), pre);
    }

    private final java.util.Map<Integer, Boolean> linear = new java.util.HashMap<>();

    /**
     * Vrai si la table 24 bits est une fonction par canal (sortie = entree pour s = 0) : les
     * tables 6 a 17. Les autres (0 a 5, 16 a 18 vises par les signatures 5F et 777F) sont
     * indexees par la palette et restent approchees par la table 8 bits.
     */
    private boolean linearTrue(int table) {
        return linear.computeIfAbsent(table, k -> {
            for (int v = 0; v < 256; v += 17) {
                for (int ch = 0; ch < 3; ch++) {
                    if (Math.abs(trueColor.channel(k, 0, v, ch) - v) > 1) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    /**
     * Meme ajustement sur la table 24 bits : chaque canal y est une fonction exacte de la
     * valeur deja a l'ecran ; pente commune (1 - alpha) et terme constant par canal.
     */
    private Blend fitTrue(int table, int s) {
        double mx = 127.5;
        double[] my = new double[3];
        for (int ch = 0; ch < 3; ch++) {
            for (int v = 0; v < 256; v++) {
                my[ch] += trueColor.channel(table, s, v, ch);
            }
            my[ch] /= 256;
        }
        double cov = 0;
        double var = 0;
        for (int ch = 0; ch < 3; ch++) {
            for (int v = 0; v < 256; v++) {
                double x = v - mx;
                cov += x * (trueColor.channel(table, s, v, ch) - my[ch]);
                var += x * x;
            }
        }
        double beta = Math.max(0, Math.min(1, cov / var));
        double alpha = 1 - beta;
        int rgb = 0;
        int pre = 0;
        for (int ch = 0; ch < 3; ch++) {
            double p = Math.max(0, Math.min(255, my[ch] - beta * mx));
            pre = pre << 8 | (int) Math.round(p);
            double c = alpha < 1e-3 ? 0 : p / alpha;
            rgb = rgb << 8 | (int) Math.round(Math.min(255, c));
        }
        return new Blend(rgb, (int) Math.round(alpha * 255), pre);
    }

    private static int channel(int rgb, int ch) {
        return rgb >> (16 - 8 * ch) & 0xFF;
    }
}
