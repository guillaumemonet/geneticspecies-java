package fr.eloane.gs.desktop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.eloane.kit.data.PortConfig;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * config_adf.json se lit, et le telechargement direct ne vise que les 19 archives publiees sur
 * Aminet par les auteurs du jeu.
 */
class ConfigTest {

    @Test
    void configParses() throws IOException {
        PortConfig c = PortConfig.load(Path.of("..", "config_adf.json"));
        assertEquals("Genetic Species", c.game());
        var download = c.data().download().orElseThrow();
        assertTrue(download.redistributable(), "download.files sans licence freeware/permission");
        assertEquals(19, download.files().size());
        for (Object f : download.files()) {
            assertTrue(f.toString().contains("https://aminet.net/game/actio/GS-FullGame"), f.toString());
        }
    }
}
