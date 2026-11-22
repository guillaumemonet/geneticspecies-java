package fov.gs.data;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Module de musique au format Tracker Packer 3 (signature « CPLX_TP3 »), un ProTracker
 * compacte. Format lu dans la routine de lecture de LevelFE.Map ($128DA et $12CEE) :
 *
 * <pre>
 * +0x00  "CPLX_TP3", +0x08 titre (20 octets)
 * +0x1C  WORD taille des fiches d'instruments (8 octets chacune)
 * +0x1E  fiches : BYTE finetune, BYTE volume, WORD longueur, WORD debut de boucle,
 *        WORD longueur de boucle (en mots)
 *        WORD nombre de positions, puis une WORD par position = motif * 8
 *        table des pistes : 4 WORD par motif (decalages depuis les donnees de notes)
 *        WORD taille des donnees de notes, donnees de notes, puis les echantillons
 * </pre>
 *
 * Une piste est un flux d'octets, une entree par ligne :
 * <ul>
 * <li>{@code 0xC0-0xFF} : lignes vides, (0x100 - (b * 2 & 0xFF)) / 2 lignes ;</li>
 * <li>{@code 0x80-0xBF} : effet seul, commande (b & 0x3F) / 2, puis l'octet de parametre ;</li>
 * <li>{@code 0x00-0x7F} : note. Octet suivant : instrument (4 bits hauts) et commande (4 bits
 * bas), suivi du parametre si la commande n'est pas nulle. Si le bit 6 de la note est mis,
 * la note vaut 0x3F - (b & 0x3F) et l'instrument prend 16 de plus.</li>
 * </ul>
 *
 * Les numeros de commande ne sont pas ceux de ProTracker : 8 est l'arpege (0 = rien), et
 * les glissements de volume (A, 5, 6) prennent un parametre signe ajoute a chaque tick.
 */
public final class Tp3Module {

    public static final String MAGIC = "CPLX_TP3";
    public static final int ROWS = 64;
    public static final int CHANNELS = 4;

    /** Instrument : volume 0-64, finetune 0-15, PCM 8 bits signe, boucle en octets (len <= 2 : sans). */
    public record Instrument(int finetune, int volume, byte[] pcm, int loopStart, int loopLength) {
    }

    /** Case d'un motif : note 1-36 (0 = aucune), instrument 1-31 (0 = aucun), commande TP3 et parametre. */
    public record Cell(int note, int instrument, int command, int param) {
        static final Cell EMPTY = new Cell(0, 0, 0, 0);
    }

    private final String title;
    private final List<Instrument> instruments;
    private final int[] positions;
    private final Map<Integer, Cell[][]> patterns;

    private Tp3Module(String title, List<Instrument> instruments, int[] positions, Map<Integer, Cell[][]> patterns) {
        this.title = title;
        this.instruments = instruments;
        this.positions = positions;
        this.patterns = patterns;
    }

    public static boolean isTp3(byte[] d, int offset) {
        return d.length >= offset + 8
                && MAGIC.equals(new String(d, offset, 8, StandardCharsets.ISO_8859_1));
    }

    public static Tp3Module parse(byte[] d) {
        if (!isTp3(d, 0)) {
            throw new GsFormatException("module TP3 attendu (CPLX_TP3)");
        }
        String title = new String(d, 8, 20, StandardCharsets.ISO_8859_1).replace("\0", "").trim();
        int descBytes = Bytes.u16(d, 0x1C);
        int count = descBytes / 8;
        int o = 0x1E + descBytes;
        int length = Bytes.u16(d, o);
        o += 2;
        int[] positions = new int[length];
        int maxPattern = 0;
        for (int i = 0; i < length; i++) {
            positions[i] = Bytes.u16(d, o + 2 * i);
            maxPattern = Math.max(maxPattern, positions[i]);
        }
        int tracks = o + 2 * length;
        int notesSize = Bytes.u16(d, tracks + 8 + maxPattern);
        int notes = tracks + 8 + maxPattern + 2;
        int samples = notes + notesSize;

        List<Instrument> instruments = new ArrayList<>();
        int s = samples;
        for (int i = 0; i < count; i++) {
            int a = 0x1E + 8 * i;
            int len = Bytes.u16(d, a + 2) * 2;
            int loopStart = Bytes.u16(d, a + 4) * 2;
            int loopLen = Bytes.u16(d, a + 6) * 2;
            Bytes.require(d, s, len, "echantillon " + (i + 1));
            instruments.add(new Instrument(Bytes.u8(d, a) & 0xF, Math.min(64, Bytes.u8(d, a + 1)),
                    java.util.Arrays.copyOfRange(d, s, s + len), loopStart, loopLen));
            s += len;
        }

        Map<Integer, Cell[][]> patterns = new HashMap<>();
        for (int p : positions) {
            if (patterns.containsKey(p)) {
                continue;
            }
            Cell[][] grid = new Cell[ROWS][CHANNELS];
            for (int ch = 0; ch < CHANNELS; ch++) {
                int ptr = notes + (short) Bytes.u16(d, tracks + p + 2 * ch);
                decodeTrack(d, ptr, grid, ch);
            }
            patterns.put(p, grid);
        }
        return new Tp3Module(title, List.copyOf(instruments), positions, patterns);
    }

    private static void decodeTrack(byte[] d, int ptr, Cell[][] grid, int ch) {
        int row = 0;
        while (row < ROWS) {
            Bytes.require(d, ptr, 1, "piste TP3");
            int b0 = Bytes.u8(d, ptr++);
            if ((b0 & 0x80) != 0) {
                if ((b0 & 0x40) != 0) {
                    int empty = (0x100 - (b0 * 2 & 0xFF)) / 2;
                    for (int k = 0; k < empty && row < ROWS; k++) {
                        grid[row++][ch] = Cell.EMPTY;
                    }
                } else {
                    grid[row++][ch] = new Cell(0, 0, (b0 & 0x3F) >> 1, Bytes.u8(d, ptr++));
                }
                continue;
            }
            int b1 = Bytes.u8(d, ptr++);
            int cmd = b1 & 0xF;
            int param = cmd != 0 ? Bytes.u8(d, ptr++) : 0;
            int note;
            int inst = b1 >> 4;
            if ((b0 & 0x40) != 0) {
                note = 0x3F - (b0 & 0x3F);
                inst += 16;
            } else {
                note = b0;
            }
            grid[row++][ch] = new Cell(note, inst, cmd, param);
        }
    }

    public String title() {
        return title;
    }

    public List<Instrument> instruments() {
        return instruments;
    }

    public int length() {
        return positions.length;
    }

    /** Lignes du motif joue a la position {@code pos} : [ligne][voie]. */
    public Cell[][] pattern(int pos) {
        return patterns.get(positions[pos]);
    }
}
