package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Fichier {@code StageNN.langue} : donnees d'une etape (une dizaine de niveaux), dont le
 * reseau des ascenseurs.
 *
 * <p>Table de 0x692 pointeurs (voir {@link GsFile}). L'entree
 * {@code 0x180 + niveau * 4 + ascenseur} (niveau en BCD : 0x38 pour le 38) vise la liste
 * des destinations de cet ascenseur : des WORD {@code (point d'arrivee << 8) | niveau},
 * terminee par 0 ; elle contient aussi l'arret courant. Le niveau 0xFE termine la partie
 * (sequence de fin, voir {@link Outro}) ; on le trouve aux niveaux 01, 11 et 38.
 * Le jeu charge le fichier de la dizaine du niveau courant ($5B25E) et le lit quand le
 * joueur est dans une cabine ($5BB84), puis haut / bas parcourent la liste ($5BC66).
 *
 * <p>Scripts des niveaux : entree 0x582 (commun a l'etape) et 0x582 + chiffre des unites
 * du niveau ; le jeu les execute a chaque image ($4F6FE), voir {@link LevelScript}.
 * Messages : entree 0x593 + n, texte code (0-25 = a-z, 0x1D-0x26 = 0-9, 0x30 = espace,
 * 0x29 . 0x2A , 0x2B : 0x27 ! 0x28 ? 0x44 ' 0x2C tiret, 0x82 = ligne suivante, 0x98 = fin) ; plusieurs messages se partagent souvent un texte.
 */
public final class StageFile {

    /** Destination « fin de la partie » dans les listes (le jeu quitte et lance LevelFE.Map). */
    public static final int END = 0xFE;
    private static final int LIFTS = 0x180;

    /** Destination d'un ascenseur : niveau (BCD) et point d'arrivee (index d'en-tete). */
    public record Destination(int level, int arrival) {

        public boolean isEnd() {
            return level == END;
        }

        /** Numero sur deux chiffres, ex. "03". */
        public String levelName() {
            return String.format(Locale.ROOT, "%02x", level);
        }
    }

    private final GsFile file;

    public StageFile(GsFile file) {
        this.file = file;
    }

    /**
     * Fichier d'etape de la dizaine du niveau (ex. "38" -> Stage03.*), langue anglaise de
     * preference ; null s'il n'y en a pas.
     */
    public static StageFile forLevel(Path dataDir, String level) throws IOException {
        return forLevel(dataDir, level, "English");
    }

    /** Idem dans la langue demandee (suffixe des fichiers : French, German...), sinon l'anglais. */
    public static StageFile forLevel(Path dataDir, String level, String language) throws IOException {
        String prefix = "Stage0" + level.charAt(0) + ".";
        for (String lang : new String[] {language, "English"}) {
            Path p = dataDir.resolve(prefix + lang);
            if (Files.exists(p)) {
                return new StageFile(GsFile.read(p));
            }
        }
        try (Stream<Path> s = Files.list(dataDir)) {
            for (Path p : s.sorted().toList()) {
                if (p.getFileName().toString().startsWith(prefix)) {
                    return new StageFile(GsFile.read(p));
                }
            }
        }
        return null;
    }

    /** Destinations de l'ascenseur {@code lift} du niveau (BCD), arret courant compris. */
    public List<Destination> destinations(int levelBcd, int lift) {
        int entry = LIFTS + levelBcd * 4 + lift;
        if (entry >= file.tableEntries() || file.pointer(entry) == -1) {
            return List.of();
        }
        byte[] data = file.payload();
        int o = file.pointer(entry);
        List<Destination> out = new ArrayList<>();
        while (true) {
            Bytes.require(data, o, 2, file.name() + " ascenseur");
            int w = Bytes.u16(data, o);
            o += 2;
            if (w == 0) {
                break;
            }
            out.add(new Destination(w & 0xFF, w >> 8));
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Rectangle du niveau {@code levelBcd} sur l'ecran d'ascenseur ($5BD38) : x1, y1, x2, y2
     * sur un ecran de 320 de large (entree n° de niveau : WORD 0 puis les quatre) ; null si
     * le niveau n'est pas dans l'etape.
     */
    public int[] levelRect(int levelBcd) {
        if (levelBcd < 0 || levelBcd >= LIFTS || levelBcd >= file.tableEntries() || file.pointer(levelBcd) == -1) {
            return null;
        }
        byte[] data = file.payload();
        int o = file.pointer(levelBcd);
        Bytes.require(data, o, 10, file.name() + " ecran d'ascenseur");
        return new int[] {Bytes.u16(data, o + 2), Bytes.u16(data, o + 4), Bytes.u16(data, o + 6), Bytes.u16(data, o + 8)};
    }

    /** Cages d'ascenseur de l'ecran d'ascenseur : x, y1, y2 (entrees 0x100 a 0x17F, $5BE20). */
    public java.util.List<int[]> liftShafts() {
        java.util.List<int[]> out = new ArrayList<>();
        byte[] data = file.payload();
        for (int e = 0x100; e < LIFTS && e < file.tableEntries(); e++) {
            int o = file.pointer(e);
            if (o != -1 && o + 6 <= data.length) {
                out.add(new int[] {Bytes.u16(data, o), Bytes.u16(data, o + 2), Bytes.u16(data, o + 4)});
            }
        }
        return out;
    }

    /** Messages fixes (entree 0x593 + n) : fiche de l'objet n (0-31). */
    public static final int MSG_ITEM = 0;
    /** Fiche de la creature du corps n (1 = 0x900) : message 32 + n. */
    public static final int MSG_CREATURE = 32;
    /** « you picked up » l'objet n : 49 + 2 n ; « this unit cannot handle » : 50 + 2 n. */
    public static final int MSG_PICKED = 49;
    public static final int MSG_ACCESS_GRANTED = 137;

    private static final int SCRIPTS = 0x582;
    private static final int MESSAGES = 0x593;

    /** Enregistrements du script commun de l'etape ; null s'il n'y en a pas. */
    public byte[] stageScript() {
        return scriptAt(SCRIPTS);
    }

    /** Enregistrements du script du niveau (BCD) ; null s'il n'y en a pas. */
    public byte[] levelScript(int levelBcd) {
        return scriptAt(SCRIPTS + (levelBcd & 0xF));
    }

    /** Copie des enregistrements de 8 octets, jusqu'a l'operation 1 comprise. */
    private byte[] scriptAt(int entry) {
        if (entry >= file.tableEntries() || file.pointer(entry) == -1) {
            return null;
        }
        byte[] data = file.payload();
        int o = file.pointer(entry);
        int end = o;
        while (true) {
            Bytes.require(data, end, 8, file.name() + " script");
            end += 8;
            if (data[end - 8] == 1) {
                return java.util.Arrays.copyOfRange(data, o, end);
            }
        }
    }

    /** Message {@code n} decode (lignes separees par un saut de ligne) ; null s'il n'existe pas. */
    public String message(int n) {
        int entry = MESSAGES + n;
        if (n < 0 || entry >= file.tableEntries() || file.pointer(entry) == -1) {
            return null;
        }
        byte[] data = file.payload();
        StringBuilder sb = new StringBuilder();
        for (int o = file.pointer(entry); o < data.length; o++) {
            int c = data[o] & 0xFF;
            if (c == 0x98) {
                break;
            }
            sb.append(decode(c));
        }
        return sb.toString().strip();
    }

    static String decode(int c) {
        if (c < 26) {
            return String.valueOf((char) ('a' + c));
        }
        if (c >= 0x1D && c <= 0x26) {
            return String.valueOf((char) ('0' + c - 0x1D));
        }
        return switch (c) {
            case 0x30 -> " ";
            case 0x82 -> "\n";
            case 0x29 -> ".";
            case 0x2A -> ",";
            case 0x27 -> "!";
            case 0x28 -> "?";
            case 0x44 -> "'";
            case 0x2B -> ":";
            case 0x2C -> "-";
            case 0x1B, 0x1C -> "\"";
            case 0x47 -> "(";
            case 0x46 -> ")";
            default -> c < 0x80 ? "" : "";
        };
    }
}
