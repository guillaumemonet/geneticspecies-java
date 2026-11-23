package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Fond des ecrans de menu (ascenseur, terminaux, options, pause...) : entree 5 des fichiers
 * {@code WinsizNNN}, une image de la taille de la vue (320 x 250 octets dans Winsiz320),
 * copiee en $56548. Ce n'est pas une image en couleurs : chaque octet est l'index s d'une
 * table de LevelNN.Alpha (celle de l'en-tete +0x32) appliquee au pixel deja a l'ecran,
 * T[s][ecran] ($5AD26). Le jeu l'installe en fondu : s est multiplie par k / 256, k allant
 * de 0 a 256 par pas de 5 a chaque image ($52C5C), et redescend a la fermeture.
 */
public final class MenuBackdrop {

    private static final int ENTRY = 5;

    private final IndexedImage image;

    private MenuBackdrop(IndexedImage image) {
        this.image = image;
    }

    /** Fond de la plus grande vue presente (Winsiz320 de preference) ; null sinon. */
    public static MenuBackdrop read(Path dataDir) throws IOException {
        for (int w = 320; w >= 128; w -= 32) {
            Path p = dataDir.resolve("Winsiz" + w);
            if (Files.exists(p)) {
                return parse(GsFile.read(p));
            }
        }
        return null;
    }

    static MenuBackdrop parse(GsFile file) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("WinSize (\\d+)\\*(\\d+)").matcher(file.name());
        if (!m.find()) {
            throw new GsFormatException(file.name() + " : taille de vue introuvable");
        }
        int w = Integer.parseInt(m.group(1));
        int h = Integer.parseInt(m.group(2));
        byte[] data = file.payload();
        int o = file.pointer(ENTRY);
        Bytes.require(data, o, w * h, file.name() + " fond des menus");
        return new MenuBackdrop(new IndexedImage(w, h, java.util.Arrays.copyOfRange(data, o, o + w * h)));
    }

    /** Index s de chaque pixel, ligne par ligne depuis le haut. */
    public IndexedImage image() {
        return image;
    }
}
