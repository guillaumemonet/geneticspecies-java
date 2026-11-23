package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ecrans de menu du jeu, lus dans {@code GeneticSpecies.Exe} : le premier bloc de code est
 * charge en $10000 ; la table $53E08 donne, pour chaque ecran, son decalage depuis $11788,
 * debut des textes. Le jeu les trace en $5A4A8.
 *
 * <p>Codage : celui des messages (0-25 lettres, 0x1D-0x26 chiffres, 0x30 espace...), plus
 * des codes de mise en page :
 * <pre>
 * 0x82 une ligne plus bas     0x84 une ligne et demie plus bas    0x81 un quart de ligne
 * 0x8A element a choisir, une ligne plus bas                        0x98 ou 0x80 fin d'ecran
 * 0xC0 t v champ de reglage : la ligne precedente est son libelle ; ses valeurs suivent
 *          la fin de l'ecran, separees par 0xCA, chaque liste close par 0xFF
 * 0xEA separe les noms des touches (liste close par 0xFF)
 * </pre>
 * Entrees utiles de la table : 0 menu des terminaux, 1 code de niveau, 2 et 4 reglages,
 * 5 mot de passe, 13 informations, 24-26 langues, 31-33 ascenseur, 34 plan, 35 fin de
 * transmission, 36 pause, 37 menu de la touche Echap, 59-63 touches.
 */
public final class GameMenus {

    public static final String FILE = "GeneticSpecies.Exe";
    private static final int CODE_BASE = 0x10000;
    private static final int TEXT_BASE = 0x11788;
    private static final int TABLE = 0x53E08;
    public static final int ENTRIES = 64;

    /** Numeros d'ecran (entrees de la table $53E08). */
    public static final int TERMINAL = 0;
    public static final int LEVEL_CODE = 1;
    public static final int ENGINE_SETTINGS = 2;
    public static final int CONFIG_SETTINGS = 4;
    public static final int PASSWORD = 5;
    public static final int INFORMATION = 13;
    public static final int LIFT_SELECTOR = 32;
    public static final int LIFT_FAILURE = 33;
    public static final int BLUEPRINT = 34;
    public static final int TRANSMISSION_END = 35;
    public static final int PAUSE = 36;
    public static final int ESCAPE = 37;

    /** Genre d'une ligne d'ecran. */
    public enum Kind {
        /** Texte seul. */
        TEXT,
        /** Element a choisir (0x8A, ou derniere ligne d'un ecran qui en a). */
        ITEM,
        /** Reglage a valeurs : libelle, puis la valeur choisie sur la ligne suivante. */
        OPTION,
        /** Saisie (code de niveau, mot de passe). */
        INPUT,
        /** Touche affectee a une commande (ecrans « player control »). */
        KEY
    }

    /**
     * Ligne : son texte, son genre, sa position depuis le haut de l'ecran (en lignes de la
     * police) et, pour un reglage, ses valeurs possibles ; la valeur s'ecrit une ligne plus bas.
     */
    public record Line(String text, Kind kind, float y, float valueY, List<String> choices) {

        Line(String text, Kind kind, float y, List<String> choices) {
            this(text, kind, y, y, choices);
        }
    }

    public record Page(int index, List<Line> lines) {

        /** Premiere ligne, qui sert de titre quand elle est entre tirets. */
        public String title() {
            for (Line l : lines) {
                if (!l.text().isBlank()) {
                    return l.text().strip();
                }
            }
            return "";
        }

        public boolean hasChoices() {
            return lines.stream().anyMatch(l -> l.kind() != Kind.TEXT);
        }
    }

    private final byte[] code;
    private final Page[] pages = new Page[ENTRIES];
    private final List<String> keyNames;

    private GameMenus(byte[] code) {
        this.code = code;
        for (int i = 0; i < ENTRIES; i++) {
            int off = Bytes.s32(code, TABLE - CODE_BASE + 4 * i);
            if (i == 0 || off > 0) {
                int at = TEXT_BASE - CODE_BASE + off;
                if (at >= 0 && at < code.length) {
                    pages[i] = parsePage(i, at);
                }
            }
        }
        keyNames = parseKeyNames();
    }

    /** Menus de l'executable du dossier, ou null s'il n'y est pas ou n'est pas celui attendu. */
    public static GameMenus readIfPresent(Path dataDir) throws IOException {
        Path p = dataDir.resolve(FILE);
        if (!Files.exists(p)) {
            return null;
        }
        byte[] code = firstCodeHunk(Files.readAllBytes(p));
        if (code == null || code.length <= TABLE - CODE_BASE + 4 * ENTRIES) {
            return null;
        }
        GameMenus m = new GameMenus(code);
        Page first = m.page(TERMINAL);
        return first != null && first.title().contains("genetic species") ? m : null;
    }

    public Page page(int index) {
        return index >= 0 && index < ENTRIES ? pages[index] : null;
    }

    /** Ecrans hors de la table (credits...), trouves par leur titre ; numeros 100 et plus. */
    private final java.util.Map<String, Page> titled = new java.util.HashMap<>();
    private final List<Page> extra = new ArrayList<>();

    /**
     * Ecran dont le titre est « - name - », ou null : d'abord dans la table, sinon cherche
     * dans les textes (ecrans des credits, absents de la table $53E08).
     */
    public Page pageTitled(String name) {
        for (Page p : pages) {
            if (p != null && p.title().replace("-", "").strip().equals(name)) {
                return p;
            }
        }
        return titled.computeIfAbsent(name, n -> {
            byte[] pat = encode("- " + n + " -");
            outer:
            for (int i = TEXT_BASE - CODE_BASE; i + pat.length < code.length; i++) {
                for (int k = 0; k < pat.length; k++) {
                    if (code[i + k] != pat[k]) {
                        continue outer;
                    }
                }
                int start = i;
                while (start > 0 && ((code[start - 1] & 0xFF) == 0x82 || (code[start - 1] & 0xFF) == 0x81)) {
                    start--;
                }
                Page p = parsePage(100 + extra.size(), start);
                extra.add(p);
                return p;
            }
            return null;
        });
    }

    /** Ecran de numero quelconque (table, ou 100 et plus pour ceux trouves par leur titre). */
    public Page anyPage(int index) {
        if (index >= 100 && index - 100 < extra.size()) {
            return extra.get(index - 100);
        }
        return page(index);
    }

    private static byte[] encode(String s) {
        byte[] out = new byte[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out[i] = (byte) (c >= 'a' && c <= 'z' ? c - 'a' : c >= '0' && c <= '9' ? 0x1D + c - '0'
                    : c == ' ' ? 0x30 : c == '-' ? 0x2C : c == '.' ? 0x29 : c == ':' ? 0x2B : 0x7F);
        }
        return out;
    }

    /** Codes tapes dans « level code », a partir de $613A6, separes par 0xFF ($60CF0). */
    private static final int CODES = 0x613A6;
    private static final int CODES_END = 0x61620;

    /**
     * Codes reconnus par le jeu, dans l'ordre de ses tests ($600A2 et suivants) : 0 a 21
     * codes de triche, 22 a 35 codes de niveau (etape 0 a 13, premier niveau de l'etape),
     * 36 niveau 38, 37 etape F, puis d'autres codes de triche.
     */
    public List<String> codes() {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (int i = CODES - CODE_BASE; i < CODES_END - CODE_BASE && i < code.length; i++) {
            int c = code[i] & 0xFF;
            if (c == 0xFF) {
                out.add(sb.toString());
                sb.setLength(0);
            } else {
                sb.append(StageFile.decode(c));
            }
        }
        return out;
    }

    /** Numero (BCD) du niveau d'un code de niveau, ou -1 ($60286-$604D0 : etape | 1). */
    public static int levelOfCode(int index) {
        if (index >= 22 && index <= 35) {
            return (index - 22) << 4 | 1;
        }
        if (index == 36) {
            return 0x38;
        }
        if (index == 37) {
            return 0xF1;
        }
        return -1;
    }

    /** Noms des touches de l'Amiga (codes clavier bruts), dans l'ordre du jeu. */
    public List<String> keyNames() {
        return keyNames;
    }

    // ------------------------------------------------------------------ lecture

    /**
     * Lecture d'un ecran comme le trace le jeu ($5A4A8) : le texte part du haut ; un code
     * 0x80+ termine la ligne en cours puis fait avancer la position (en lignes) : bit 0 un
     * quart, bit 1 une ligne (un quart si le bit 0 y est aussi), bit 2 une ligne et demie ;
     * bit 3 : la ligne terminee est a choisir ; bit 4 (0x98) ou 0x80 seul : fin d'ecran ;
     * bit 6 (0xC0) : champ de reglage ; sa valeur occupe la ligne courante ($5A63A).
     */
    private Page parsePage(int index, int at) {
        List<Line> lines = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        float y = 0;
        List<Integer> optionLines = new ArrayList<>();
        List<Integer> inputLines = new ArrayList<>();
        java.util.Map<Integer, Float> fieldY = new java.util.HashMap<>();
        int options = 0;
        int i = at;
        if ((code[i] & 0xFF) == 0x80) {
            i++;                                       // entree 31 : commence par un separateur
        }
        for (; i < code.length; i++) {
            int c = code[i] & 0xFF;
            if (c < 0x80) {
                sb.append(StageFile.decode(c));
                continue;
            }
            if ((c & 0x40) != 0) {
                // champ : la ligne precedente est son libelle (deja terminee par 0x82)
                if (!sb.isEmpty()) {
                    lines.add(new Line(sb.toString(), Kind.TEXT, y, List.of()));
                    sb.setLength(0);
                }
                if (!lines.isEmpty()) {
                    fieldY.put(lines.size() - 1, y);
                    if ((code[i + 1] & 0xFF) == 0xFF) {
                        inputLines.add(lines.size() - 1);    // saisie libre (mot de passe)
                    } else {
                        optionLines.add(lines.size() - 1);
                        options++;
                    }
                }
                i += 2;
                y += 1;                                // la valeur, close par 0xCA, prend une ligne
                continue;
            }
            boolean choose = (c & 0x08) != 0;
            if (!sb.isEmpty() || choose) {
                lines.add(new Line(sb.toString(), choose ? Kind.ITEM : Kind.TEXT, y, List.of()));
                sb.setLength(0);
            }
            if (c == 0x80 || (c & 0x10) != 0) {
                break;
            }
            float d = 1;
            if ((c & 0x01) != 0) {
                d = 0.25f;
                y += d;
            }
            if ((c & 0x02) != 0) {
                y += d;
            }
            if ((c & 0x04) != 0) {
                y += d / 2 + 1;
            }
        }
        for (int li : inputLines) {
            Line l = lines.get(li);
            lines.set(li, new Line(l.text(), Kind.INPUT, l.y(), fieldY.get(li), List.of()));
        }
        // valeurs des reglages, apres la fin de l'ecran ; sans liste (ecrans des touches),
        // les champs sont des touches
        int j = i + 1;
        if (options > 0 && !looksLikeList(j)) {
            for (int li : optionLines) {
                Line l = lines.get(li);
                lines.set(li, new Line(l.text(), Kind.KEY, l.y(), fieldY.get(li), List.of()));
            }
            options = 0;
        }
        for (int k = 0; k < options; k++) {
            List<String> choices = new ArrayList<>();
            StringBuilder ch = new StringBuilder();
            while (j < code.length) {
                int c = code[j++] & 0xFF;
                if (c == 0xFF) {
                    break;
                }
                if (c == 0xCA) {
                    choices.add(ch.toString().strip());
                    ch.setLength(0);
                } else if (c < 0x80) {
                    ch.append(StageFile.decode(c));
                }
            }
            int li = optionLines.get(k);
            Line l = lines.get(li);
            boolean input = choices.size() <= 1;
            lines.set(li, new Line(l.text(), input ? Kind.INPUT : Kind.OPTION, l.y(), fieldY.get(li),
                    Collections.unmodifiableList(choices)));
        }
        return new Page(index, Collections.unmodifiableList(lines));
    }

    /** Une liste de valeurs : un separateur 0xCA avant tout code de mise en page. */
    private boolean looksLikeList(int j) {
        for (int k = j; k < code.length && k < j + 64; k++) {
            int c = code[k] & 0xFF;
            if (c == 0xCA) {
                return true;
            }
            if (c >= 0x80) {
                return false;
            }
        }
        return false;
    }

    private List<String> parseKeyNames() {
        // liste des noms de touches : premier nom « spooky key », separes par 0xEA
        for (int i = TEXT_BASE - CODE_BASE; i < code.length - 1; i++) {
            if ((code[i] & 0xFF) == 0xEA) {
                int s = i - 1;
                while (s > 0 && (code[s - 1] & 0xFF) < 0x80) {
                    s--;
                }
                List<String> out = new ArrayList<>();
                StringBuilder sb = new StringBuilder();
                for (int j = s; j < code.length; j++) {
                    int c = code[j] & 0xFF;
                    if (c == 0xFF) {
                        break;
                    }
                    if (c == 0xEA) {
                        out.add(sb.toString());
                        sb.setLength(0);
                    } else {
                        sb.append(StageFile.decode(c));
                    }
                }
                return Collections.unmodifiableList(out);
            }
        }
        return List.of();
    }

    /**
     * Premier bloc CODE ou DATA d'un executable Amiga (format « hunk » : 0x3F3, noms,
     * tailles, puis les blocs 0x3E9 / 0x3EA suivis de leurs relocations 0x3EC). Les textes
     * et la table des menus n'ont pas besoin des relocations (decalages relatifs).
     */
    static byte[] firstCodeHunk(byte[] exe) {
        if (exe.length < 8 || Bytes.s32(exe, 0) != 0x3F3) {
            return null;
        }
        int o = 4;
        while (Bytes.s32(exe, o) != 0) {
            o += 4 + 4 * Bytes.s32(exe, o);
        }
        o += 4;
        int n = Bytes.s32(exe, o);
        o += 12 + 4 * n;
        while (o + 8 <= exe.length) {
            int t = Bytes.s32(exe, o) & 0x3FFFFFFF;
            if (t == 0x3E9 || t == 0x3EA) {
                int size = Bytes.s32(exe, o + 4) * 4;
                return java.util.Arrays.copyOfRange(exe, o + 8, o + 8 + size);
            }
            return null;
        }
        return null;
    }
}
