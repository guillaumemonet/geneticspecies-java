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
 * <p>Les autres entrees (textes, zones) restent a identifier.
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
        String prefix = "Stage0" + level.charAt(0) + ".";
        Path english = dataDir.resolve(prefix + "English");
        if (Files.exists(english)) {
            return new StageFile(GsFile.read(english));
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
}
