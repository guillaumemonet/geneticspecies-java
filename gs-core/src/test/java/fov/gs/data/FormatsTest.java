package fov.gs.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests sur des fichiers fabriques ici : aucune donnee du jeu dans le depot. Les tests
 * sur les vrais fichiers ne tournent qu'avec -Dgs.data=<dossier GeneticSpecies>.
 */
class FormatsTest {

    /** Fichier Genetic_Species avec table : {@code table} en decalages bruts, -1 = nul. */
    private static byte[] gsFile(String name, int[] table, byte[] data) {
        byte[] payload = new byte[table.length * 4 + data.length];
        for (int i = 0; i < table.length; i++) {
            putLong(payload, 4 * i, table[i]);
        }
        System.arraycopy(data, 0, payload, table.length * 4, data.length);
        byte[] f = new byte[GsFile.HEADER_SIZE + payload.length];
        System.arraycopy("Genetic_Species.".getBytes(StandardCharsets.US_ASCII), 0, f, 0, 16);
        System.arraycopy(String.format("%-16s", name).getBytes(StandardCharsets.US_ASCII), 0, f, 16, 16);
        int flags = 0x8000 | table.length;
        f[32] = (byte) (flags >> 8);
        f[33] = (byte) flags;
        int sum = 0;
        for (int i = 0; i < 32; i += 4) {
            sum += Bytes.s32(f, i);
        }
        sum = (sum & 0xFFFF0000) | ((sum + flags) & 0xFFFF);
        putLong(f, 34, sum);
        int ps = 0;
        for (int i = 0; i + 4 <= payload.length; i += 4) {
            ps += Bytes.s32(payload, i);
        }
        for (int i = payload.length & ~3; i < payload.length; i++) {
            ps = (ps & 0xFFFFFF00) | ((ps + (payload[i] & 0xFF)) & 0xFF);
        }
        putLong(f, 38, ps);
        System.arraycopy(payload, 0, f, GsFile.HEADER_SIZE, payload.length);
        return f;
    }

    private static int[] empty(int n) {
        int[] t = new int[n];
        Arrays.fill(t, -1);
        return t;
    }

    private static void putLong(byte[] d, int o, int v) {
        d[o] = (byte) (v >>> 24);
        d[o + 1] = (byte) (v >>> 16);
        d[o + 2] = (byte) (v >>> 8);
        d[o + 3] = (byte) v;
    }

    @Test
    void conteneurEtTable() {
        GsFile f = GsFile.parse(gsFile("Level01 Map", new int[]{5, -1}, new byte[]{1, 2, 3, 4, 5, 6, 7}), "test");
        assertEquals("Level01 Map", f.name());
        assertTrue(f.hasTable());
        assertEquals(2, f.tableEntries());
        assertEquals(8, f.dataBase());
        assertEquals(8 + 5, f.pointer(0));
        assertEquals(-1, f.pointer(1));
        assertTrue(f.headerChecksumOk());
        assertTrue(f.payloadChecksumOk());
        assertArrayEquals(new byte[]{1, 2, 3}, Arrays.copyOfRange(f.payload(), 8, 11));
        assertThrows(GsFormatException.class, () -> GsFile.parse(new byte[64], "vide"));
    }

    @Test
    void sommeDeControleFausseDetectee() {
        byte[] f = gsFile("x", new int[]{0}, new byte[]{9, 9});
        f[f.length - 1] ^= 1;
        assertFalse(GsFile.parse(f, "test").payloadChecksumOk());
    }

    @Test
    void niveauComplet() {
        int grids = LevelMap.WIDTH * LevelMap.HEIGHT * 2;
        int header = 2 * grids;
        int objects = header + 0x40;
        int palette = objects + 0x40;
        int[] table = empty(8);
        table[0] = 0;
        table[1] = header;
        table[2] = objects;
        table[3] = palette;
        table[5] = grids + 2;
        byte[] data = new byte[palette + Palette.BYTES];
        // cellule (x=3, y=2) : mur visible, bande 0x1D
        int cell = 2 * (2 * LevelMap.WIDTH + 3);
        data[cell] = (byte) 0xDA;
        data[cell + 1] = 0x1D;
        // seconde grille, meme cellule
        data[grids + cell + 1] = 0x70;
        // emprunts : Alpha=07, ..., Walls=01
        byte[] borrow = "070102050101".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(borrow, 0, data, header + 0x22, borrow.length);
        // objets : (rangee 5, colonne 6, type 0x33) puis (1, 2, 0x0D12, params 00010004)
        byte[] list = {5, 6, 0, 0x33, 1, 2, 0x0D, 0x12, 0, 1, 0, 4, (byte) 0xFF, (byte) 0xFF};
        System.arraycopy(list, 0, data, objects, list.length);
        putLong(data, palette + 4 * 7, 0x00123456);

        LevelMap map = new LevelMap(GsFile.parse(gsFile("Level01 Map", table, data), "test"));
        assertEquals(0x123456, map.palette().rgb(7));
        int c = map.wallCell(3, 2);
        assertTrue(LevelMap.isTexturedWall(c));
        assertEquals(0x1D, LevelMap.wallStrip(c));
        assertFalse(LevelMap.isSolid(map.wallCell(4, 2)));
        assertEquals(0x70, map.auxCell(3, 2));
        assertEquals("07", map.borrowedLevel(LevelMap.Borrowed.ALPHA));
        assertEquals("01", map.borrowedLevel(LevelMap.Borrowed.WALLS));
        assertEquals(List.of(new LevelMap.Placement(5, 6, 0x33, -1), new LevelMap.Placement(1, 2, 0x0D12, 0x00010004)),
                map.placements());
    }

    @Test
    void textureRemiseALEndroit() {
        int[] table = new int[258];     // 0 = bande inutilisee, comme dans le jeu
        table[256] = 0;
        table[4] = 0x80; // texture 1 = bandes 4..7 ; seule la bande 4 existe
        byte[] data = new byte[0x80 + WallTextures.STRIP_BYTES];
        data[0x80 + 5] = 42;                   // colonne stockee 0, ligne 5 -> x = 127
        data[0x80 + WallTextures.SIZE] = 7;    // colonne stockee 1, ligne 0 -> x = 126
        WallTextures w = new WallTextures(GsFile.parse(gsFile("Level01 Walls", table, data), "test"));
        assertEquals(List.of(1), w.present());
        assertFalse(w.exists(0));
        IndexedImage t = w.texture(1);
        assertEquals(42, t.index(127, 5));
        assertEquals(7, t.index(126, 0));
        assertEquals(0, t.index(0, 0));
    }

    @Test
    void bandeHorsFichierRefusee() {
        int[] table = new int[258];
        table[0] = 0x10;
        byte[] f = gsFile("x", table, new byte[100]);
        assertThrows(GsFormatException.class, () -> new WallTextures(GsFile.parse(f, "test")));
    }

    @Test
    void solsLusDansLAtlas() {
        int[] table = empty(32);
        int[] q = {0x18000, 0x10000, 0x10080, 0x10000}; // entree 2, second bloc
        System.arraycopy(q, 0, table, 8, 4);
        byte[] data = new byte[2 * 256 * 256];
        data[0x10080 + 3 * 256 + 4] = 9; // haut-droit, x=4 y=3
        GsFile file = GsFile.parse(gsFile("Level01 Floors", table, data), "test");
        FloorTextures fl = new FloorTextures(file);
        assertFalse(fl.exists(0));
        assertTrue(fl.exists(2));
        assertEquals(file.dataBase() + 0x10000, fl.blockOffset(2));
        assertEquals(9, fl.texture(2).index(128 + 4, 3));
        assertEquals(9, fl.quadrant(2, 2).index(4, 3));
        assertEquals(0, fl.quadrant(2, 1).index(4, 3));
    }

    @Test
    void sonsAvecEnTete() {
        int[] table = empty(256);
        byte[] data = new byte[16 + 3];
        // en-tete : 0, volume 0x0100, priorite 0x7B, pas de boucle, 16726 Hz, 3 echantillons
        byte[] hdr = {0, 0, 0, 0, 1, 0, 0, 0x7B, (byte) 0xFF, (byte) 0xFF, 0x41, 0x56, 0, 0, 0, 3};
        System.arraycopy(hdr, 0, data, 0, 16);
        data[16] = -5;
        table[10] = 16;
        table[11] = 16;
        SampleBank b = new SampleBank(GsFile.parse(gsFile("Level01 Samples", table, data), "test"));
        SampleBank.Sound s = b.info(10);
        assertEquals(16726, s.frequency());
        assertEquals(0x100, s.volume());
        assertEquals(0x7B, s.priority());
        assertFalse(s.loops());
        assertArrayEquals(new byte[]{-5, 0, 0}, b.pcm(10));
        assertEquals(10, b.canonical(11));
        assertFalse(b.exists(0));
    }

    @Test
    void spriteEnColonnes() {
        // image de 2 colonnes : colonne 0 vide, colonne 1 = segments (y=0,n=2) et (y=5,n=1)
        byte[] img = {0, 2, 0, 0, 9, (byte) 0xFF, (byte) 0xFF, 0, 9,
            0, 2, 11, 12, 5, 1, 13, 0, 0, 0};
        int[] table = empty(3);
        table[1] = 0;
        ObjectFrames ob = new ObjectFrames(GsFile.parse(gsFile("Level01 Objects", table, img), "test"));
        assertFalse(ob.exists(0));
        ObjectFrames.Frame f = ob.frame(1);
        assertEquals(2, f.image().width());
        assertEquals(6, f.image().height());
        assertEquals(9, f.flags());
        assertEquals(11, f.image().index(1, 0));
        assertEquals(12, f.image().index(1, 1));
        assertEquals(13, f.image().index(1, 5));
        assertTrue(f.opaque()[5 * 2 + 1]);
        assertFalse(f.opaque()[2 * 2 + 1]);
        assertFalse(f.opaque()[0]);
    }

    @Test
    void vraiesDonnees() throws IOException {
        String data = System.getProperty("gs.data");
        assumeTrue(data != null, "-Dgs.data non fourni");
        Path dir = Path.of(data);
        assumeTrue(Files.isDirectory(dir), dir + " introuvable");

        int checked = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "Level??.*")) {
            for (Path p : ds) {
                byte[] raw = Files.readAllBytes(p);
                if (!GsFile.isGsFile(raw)) {
                    continue;
                }
                GsFile f = GsFile.parse(raw, p.toString());
                assertTrue(f.headerChecksumOk(), p + " : somme de l'en-tete");
                if (f.hasTable()) {
                    assertTrue(f.payloadChecksumOk(), p + " : somme des donnees");
                }
                checked++;
            }
        }
        assertTrue(checked > 100, checked + " fichiers verifies");

        Palette pal = new LevelMap(GsFile.read(dir.resolve("Level01.Map"))).palette();
        assertEquals(0x000000, pal.rgb(0));
        assertEquals(0x050505, pal.rgb(1));
        assertEquals(0xFFFFFF, pal.rgb(47));

        // Level05 n'a pas de Walls ni de Samples : il prend ceux du niveau 01
        LevelMap l05 = new LevelMap(GsFile.read(dir.resolve("Level05.Map")));
        assertEquals("01", l05.borrowedLevel(LevelMap.Borrowed.WALLS));
        assertEquals("01", l05.borrowedLevel(LevelMap.Borrowed.SAMPLES));
        assertEquals("05", l05.borrowedLevel(LevelMap.Borrowed.OBJECTS));

        // Sur tous les niveaux : liste d'objets lisible, aucun objet dans la roche
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "Level[0-9][0-9].Map")) {
            for (Path p : ds) {
                LevelMap map = new LevelMap(GsFile.read(p));
                List<LevelMap.Placement> objs = map.placements();
                assertTrue(objs.size() > 50, p + " : " + objs.size() + " objets");
                for (LevelMap.Placement o : objs) {
                    assertFalse(LevelMap.isSolid(map.wallCell(o.column(), o.row())), p + " : " + o);
                }
                for (LevelMap.Enemy e : map.enemies()) {
                    assertFalse(LevelMap.isSolid(map.wallCell(e.column(), e.row())), p + " : " + e);
                    assertTrue(e.type() >= 0x900 && e.type() < 0xD00 && (e.type() - 0x900) % 64 == 0, p + " : " + e);
                    assertEquals(0, e.angle() % 384, p + " : " + e);
                }
                LevelMap.Start s = map.playerStart();
                assertFalse(LevelMap.isSolid(map.wallCell(s.x() / LevelMap.CELL_UNITS, s.z() / LevelMap.CELL_UNITS)),
                        p + " : depart " + s);
            }
        }

        GsFile walls = GsFile.read(dir.resolve("Level01.Walls"));
        assertEquals(258, walls.tableEntries());
        assertTrue(new WallTextures(walls).present().size() > 40);

        SampleBank sb = new SampleBank(GsFile.read(dir.resolve("Level01.Samples")));
        int sounds = 0;
        for (int s = 0; s < SampleBank.SOUNDS; s++) {
            if (sb.exists(s)) {
                int hz = sb.info(s).frequency();
                assertTrue(hz >= 4000 && hz <= 48000, "son " + s + " : " + hz + " Hz");
                sounds++;
            }
        }
        assertTrue(sounds > 100);
    }
}
