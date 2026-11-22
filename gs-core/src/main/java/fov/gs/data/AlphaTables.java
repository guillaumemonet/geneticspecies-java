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
 * l'equivalent lineaire le plus proche : T[s][d] ~ alpha * C + (1 - alpha) * d.
 */
public final class AlphaTables {

    public static final int ENTRIES = 16;
    public static final int TABLE = 256 * 256;

    /** Couleur {@code 0xRRGGBB} et opacite 0-255 equivalentes a un index de sprite. */
    public record Blend(int rgb, int alpha) {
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
        if (alpha < 1e-3) {
            return new Blend(0, 0);
        }
        int rgb = 0;
        for (int ch = 0; ch < 3; ch++) {
            double c = (mt[ch] - beta * md[ch]) / alpha;
            rgb = rgb << 8 | (int) Math.round(Math.max(0, Math.min(255, c)));
        }
        return new Blend(rgb, (int) Math.round(alpha * 255));
    }

    private static int channel(int rgb, int ch) {
        return rgb >> (16 - 8 * ch) & 0xFF;
    }
}
