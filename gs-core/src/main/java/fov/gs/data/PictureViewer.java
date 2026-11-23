package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pages de briefing {@code ViewerN.Pictures} (« Genetic_Species.Picture Viewer N »), que le
 * jeu montre en arrivant dans l'etape N (niveaux N0 a N9, $5EF5C puis $60D18).
 *
 * <p>Table de 85 entrees, par groupes de 17 : entrees 0 a 15 du groupe = la page dans chacune
 * des 16 langues (ordre de la table $5AF60 : {@link #LANGUAGES}), entree 16 = sa palette
 * (256 x 0RGB). Une page fait 320 x 256 en 8 plans non entrelaces de 10240 octets. Le jeu
 * enchaine les groupes jusqu'a une entree absente, avec un fondu et l'attente d'une touche.
 */
public final class PictureViewer {

    /** Langues dans l'ordre du jeu ; le nom est aussi le suffixe des fichiers StageNN. */
    public static final List<String> LANGUAGES = List.of("Croatian", "Danish", "Dutch", "English", "Finnish",
            "French", "German", "Italian", "Norwegian", "Portugues", "Brazil", "Polish", "Serbian", "Spanish",
            "Swedish", "Slovak");
    public static final int WIDTH = 320;
    public static final int HEIGHT = 256;
    private static final int GROUP = 17;
    private static final int PLANE = WIDTH / 8 * HEIGHT;

    /** Page : image et palette. */
    public record Page(IndexedImage image, Palette palette) {
    }

    private final GsFile file;

    public PictureViewer(GsFile file) {
        this.file = file;
    }

    /** Fichier de l'etape (chiffre des dizaines du niveau) ; null s'il n'existe pas. */
    public static PictureViewer forStage(Path dataDir, char stage) throws IOException {
        Path p = dataDir.resolve("Viewer" + stage + ".Pictures");
        return Files.exists(p) ? new PictureViewer(GsFile.read(p)) : null;
    }

    /** Index de langue du jeu (3 = anglais si le nom est inconnu). */
    public static int languageIndex(String name) {
        for (int i = 0; i < LANGUAGES.size(); i++) {
            if (LANGUAGES.get(i).toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
                return i;
            }
        }
        return 3;
    }

    /** Pages dans la langue {@code language} (index), jusqu'a la premiere absente. */
    public List<Page> pages(int language) {
        List<Page> out = new ArrayList<>();
        byte[] data = file.payload();
        for (int g = 0; (g + 1) * GROUP <= file.tableEntries(); g++) {
            int img = file.pointer(g * GROUP + language);
            int pal = file.pointer(g * GROUP + 16);
            if (img == -1 || pal == -1) {
                break;
            }
            Bytes.require(data, img, 8 * PLANE, file.name() + " page " + g);
            out.add(new Page(Outro.planar(data, img, WIDTH, HEIGHT, 8, PLANE), Palette.read0rgb(data, pal)));
        }
        return out;
    }
}
