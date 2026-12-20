package fov.gs.game;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Reglages des menus du jeu (« save settings »), l'equivalent de ENVARC:Genetic.Prefs :
 * fichier {@code ~/.genetic-species-java/preferences.properties}. Cles : libelle du reglage
 * tel qu'ecrit dans le jeu (« always run: ») et valeur choisie (texte du jeu) ; touches :
 * « touche.<libelle> » et code jME.
 */
final class Preferences {

    private final Properties p = new Properties();
    private final Path file;

    Preferences(Path file) {
        this.file = file;
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException e) {
                System.err.println("Preferences illisibles : " + e.getMessage());
            }
        }
    }

    static Path defaultFile() {
        return GameSave.home().resolve("preferences.properties");
    }

    String get(String key) {
        return p.getProperty(key);
    }

    void set(String key, String value) {
        p.setProperty(key, value);
    }

    boolean save() {
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "Genetic Species - reglages");
            }
            return true;
        } catch (IOException e) {
            System.err.println("Preferences non enregistrees : " + e.getMessage());
            return false;
        }
    }

    java.util.Set<String> keys() {
        return p.stringPropertyNames();
    }
}
