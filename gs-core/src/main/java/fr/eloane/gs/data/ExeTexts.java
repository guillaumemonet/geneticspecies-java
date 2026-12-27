package fr.eloane.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Textes de l'interface ranges dans l'executable {@code GeneticSpecies.Exe} (menus, options,
 * pause, ascenseur...), dans le codage des messages des fichiers StageNN (voir
 * {@link StageFile#message}) : 0-25 lettres, 0x30 espace, 0x82 saut de ligne, 0x98 fin.
 * Lus a la volee : rien n'est recopie dans le depot.
 */
public final class ExeTexts {

    public static final String FILE = "GeneticSpecies.Exe";
    /** Plus court texte retenu (en caracteres), pour ne pas prendre du code pour du texte. */
    private static final int MIN_LENGTH = 4;

    private final List<String> texts;

    private ExeTexts(List<String> texts) {
        this.texts = Collections.unmodifiableList(texts);
    }

    /** Textes de l'executable du dossier, ou null s'il n'y est pas. */
    public static ExeTexts readIfPresent(Path dataDir) throws IOException {
        Path p = dataDir.resolve(FILE);
        return Files.exists(p) ? parse(Files.readAllBytes(p)) : null;
    }

    /**
     * Toute suite de codes de caractere terminee par 0x98, sans autre octet, est un texte ;
     * les suites trop courtes ou faites seulement d'espaces sont ecartees.
     */
    public static ExeTexts parse(byte[] exe) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        int letters = 0;
        for (byte b : exe) {
            int c = b & 0xFF;
            if (c == 0x98) {
                if (letters >= MIN_LENGTH) {
                    out.add(sb.toString().strip());
                }
                sb.setLength(0);
                letters = 0;
                continue;
            }
            String s = StageFile.decode(c);
            if (s == null || s.isEmpty()) {
                sb.setLength(0);
                letters = 0;
                continue;
            }
            sb.append(s);
            if (Character.isLetterOrDigit(s.charAt(0))) {
                letters++;
            }
        }
        return new ExeTexts(out);
    }

    public List<String> all() {
        return texts;
    }

    /** Premier texte qui contient {@code fragment}, ou null. */
    public String find(String fragment) {
        for (String t : texts) {
            if (t.contains(fragment)) {
                return t;
            }
        }
        return null;
    }
}
