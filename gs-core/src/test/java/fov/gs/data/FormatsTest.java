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
        int objects = header + 0x80;
        int palette = objects + 0x40;
        int enemies = palette + Palette.BYTES;
        int[] table = empty(8);
        table[0] = 0;
        table[1] = header;
        table[2] = objects;
        table[3] = palette;
        table[4] = enemies;
        table[5] = grids + 2;
        byte[] data = new byte[enemies + 2 + 6];
        // depart : angle 384, x = 104 * 64, z = 4 * 64 ; periode du plafond 6
        byte[] start = {0x01, (byte) 0x80, 0x1A, 0x00, 0x01, 0x00};
        System.arraycopy(start, 0, data, header, start.length);
        data[header + 0x61] = 6;
        // un ennemi : type 0x980, rangee 0x10, colonne 0x68, angle 768
        byte[] en = {0, 1, 0x09, (byte) 0x80, 0x10, 0x68, 0x03, 0x00};
        System.arraycopy(en, 0, data, enemies, en.length);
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
        assertTrue(LevelMap.isSolid(c));
        assertTrue(map.isVisibleWall(3, 2));       // touche des cases ouvertes
        assertFalse(map.isVisibleWall(4, 2));      // case ouverte
        assertEquals(0x1D, LevelMap.wallStrip(c));
        assertFalse(LevelMap.isSolid(map.wallCell(4, 2)));
        assertEquals(0x70, map.auxCell(3, 2));
        assertEquals("07", map.borrowedLevel(LevelMap.Borrowed.ALPHA));
        assertEquals("01", map.borrowedLevel(LevelMap.Borrowed.WALLS));
        assertEquals(List.of(new LevelMap.Placement(5, 6, 0x33, -1), new LevelMap.Placement(1, 2, 0x0D12, 0x00010004)),
                map.placements());
        assertEquals(new LevelMap.Start(104 * 64, 4 * 64, 384), map.playerStart());
        assertEquals(List.of(new LevelMap.Enemy(0x980, 0x10, 0x68, 768)), map.enemies());
        assertEquals(0, map.floorAnimationPeriod());
        assertEquals(6, map.ceilingAnimationPeriod());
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
    void tablesDeMelange() {
        int[] table = empty(16);
        table[1] = 0;
        table[2] = AlphaTables.TABLE;
        byte[] data = new byte[2 * AlphaTables.TABLE];
        for (int s = 0; s < 256; s++) {
            for (int d = 0; d < 256; d++) {
                data[s * 256 + d] = (byte) d;                        // table 1 : decor intact
                data[AlphaTables.TABLE + s * 256 + d] = (byte) 255;  // table 2 : toujours l'index 255
            }
        }
        // palette : rampe de gris
        byte[] pal = new byte[Palette.BYTES];
        for (int i = 0; i < 256; i++) {
            putLong(pal, 4 * i, i << 16 | i << 8 | i);
        }
        Palette p = Palette.read0rgb(pal, 0);
        AlphaTables at = new AlphaTables(GsFile.parse(gsFile("Level01 Alpha", table, data), "test"));
        assertFalse(at.exists(0));
        assertEquals(0, at.fit(1, 7, p).alpha());
        AlphaTables.Blend b = at.fit(2, 7, p);
        assertEquals(255, b.alpha());
        assertEquals(0xFFFFFF, b.rgb());
        assertEquals(255, at.apply(2, 3, 4));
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
        // sol : bloc 0 puis bloc 2 (pointeurs au milieu des blocs) ; plafond : bloc 1
        table[0] = 0x8000;
        table[4] = 0x28000;
        table[16] = 0x18000;
        byte[] data = new byte[3 * 256 * 256];
        data[3 * 256 + 4] = 7;              // bloc 0, x=4 y=3
        data[0x10000 + 5] = 8;              // bloc 1, x=5 y=0
        data[0x20000 + 256 + 1] = 9;        // bloc 2, x=1 y=1
        FloorTextures fl = new FloorTextures(GsFile.parse(gsFile("Level01 Floors", table, data), "test"));
        assertEquals(2, fl.floorVariants().size());
        assertEquals(7, fl.floorVariants().get(0).index(4, 3));
        assertEquals(9, fl.floorVariants().get(1).index(1, 1));
        assertEquals(1, fl.ceilingVariants().size());
        assertEquals(8, fl.ceilingVariants().get(0).index(5, 0));
        assertEquals(3, fl.allBlocks().size());

        table[0] = 0x8040; // pas un milieu de bloc
        assertThrows(GsFormatException.class,
                () -> new FloorTextures(GsFile.parse(gsFile("Level01 Floors", table, data), "test")));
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
        assertEquals(ObjectFrames.BOX, f.image().height()); // boite de la hauteur d'un mur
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

        // Sur tous les niveaux : sol et plafond lisibles, plages d'animation des objets places
        // pointant sur des images visibles
        int doorSounds = 0;
        int doorSoundsFound = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "Level[0-9][0-9].Map")) {
            for (Path p : ds) {
                Level level = Level.load(dir, p.getFileName().toString().substring(5, 7));
                assertFalse(level.floors().floorVariants().isEmpty());
                assertFalse(level.floors().ceilingVariants().isEmpty());
                // zones de sol : depart en variante 0, variantes demandees presentes dans Floors
                int[] zones = level.map().floorVariants();
                LevelMap.Start st = level.map().playerStart();
                assertEquals(0, zones[st.z() / LevelMap.CELL_UNITS * LevelMap.WIDTH + st.x() / LevelMap.CELL_UNITS],
                        p + " : variante du depart");
                int maxVariant = java.util.Arrays.stream(zones).max().orElse(0);
                assertTrue(maxVariant < level.floors().floorVariants().size(),
                        p + " : variante " + maxVariant + " sur " + level.floors().floorVariants().size());
                ObjectFrames of = level.objects();
                for (LevelMap.Placement o : level.map().placements()) {
                    if (o.type() > 0xFF || !of.visible(o.type())) {
                        continue;
                    }
                    ObjectFrames.ObjectType t = of.objectType(o.type());
                    assertEquals(o.type(), t.number(), p + " : numero du descripteur");
                    if (t.hasIdleAnimation()) {
                        // une image vide dans une animation = objet eteint (clignotement)
                        for (int f = t.idleFirst(); f <= t.idleLast(); f++) {
                            assertTrue(of.exists(f), p + " : type " + Integer.toHexString(o.type()) + " image " + f);
                        }
                    }
                }
                for (LevelMap.Placement o : level.map().placements()) {
                    if (!o.isPanel() || !of.exists(o.type()) || !of.objectType(o.type()).triggered()) {
                        continue;
                    }
                    // 0 = porte silencieuse ; un son absent de la banque n'est pas joue non plus
                    // (le jeu saute les pointeurs nuls, $5233E) : ex. porte 0xD15 du niveau 33
                    int s = of.sound(ObjectFrames.SoundEvent.OPEN, o.type());
                    if (s != 0) {
                        doorSounds++;
                        if (level.samples().exists(s)) {
                            doorSoundsFound++;
                        }
                    }
                }
                for (LevelMap.Enemy e : level.map().enemies()) {
                    // fiche d'ennemi : son numero, une resistance, la mort en images 56-63
                    ObjectFrames.EnemyType et = of.enemyType(e.type());
                    assertEquals(e.type(), et.number(), p + " : fiche " + Integer.toHexString(e.type()));
                    assertTrue(et.strength() > 0, p + " : resistance " + et);
                    assertEquals(e.type() + 56, et.deathFirst(), p + " : mort " + Integer.toHexString(e.type()));
                    assertEquals(e.type() + 63, et.deathLast(), p + " : mort " + Integer.toHexString(e.type()));
                    for (int d = 0; d < ObjectFrames.DIRECTIONS; d++) {
                        assertTrue(of.visible(e.type() + d), p + " : ennemi " + Integer.toHexString(e.type()));
                    }
                }
            }
        }

        // Halo des lampes du niveau 01 (image 0x35, table 8) : le coeur (index 143) eclaire
        // vers le blanc opaque, le bord (index 128) est presque transparent
        Level l01 = Level.load(dir, "01");
        // assombrissement du niveau 01 : d0 = 12000, d1 = 0, d2 = 0 -> L(i) = (i + 1) * 12000 >> 16
        int[] shade = l01.map().shadeLevels();
        assertEquals(0, shade[0]);
        assertEquals((1001 * 12000) >> 16, shade[1000]);
        assertEquals(255, shade[LevelMap.SHADE_STEPS - 1]);
        assertEquals(4, l01.map().shadeTable());
        // la table d'ombrage multiplie chaque couleur par (1 - L/255) : le blanc (index 47) devient 255 - L
        assertEquals(0x7C7C7C, l01.palette().rgb(l01.alpha().apply(4, 128, 47)));
        assertEquals(237, l01.objects().sound(ObjectFrames.SoundEvent.OPEN, 0xD12));
        assertEquals(245, l01.objects().sound(ObjectFrames.SoundEvent.CLOSE, 0xD12));
        assertEquals(0, l01.objects().sound(ObjectFrames.SoundEvent.OPEN, 0x10));
        assertEquals(8, l01.objects().frame(0x35).flags() & 0xFF);
        AlphaTables.Blend core = l01.alpha().fit(8, 143, l01.palette());
        assertTrue(core.alpha() > 240 && (core.rgb() & 0xFF) > 240 && (core.rgb() >> 16) > 240, core.toString());
        assertTrue(l01.alpha().fit(8, 128, l01.palette()).alpha() < 40);
        // explosion (image 0x0A, table 9, presque additive) : feu orange une fois prémultiplié
        ObjectFrames.Frame boom = l01.objects().frame(0x0A);
        int table = boom.flags() & 0xFF;
        long[] sum = new long[3];
        for (int i = 0; i < boom.opaque().length; i++) {
            if (boom.opaque()[i]) {
                int c = l01.alpha().fit(table, boom.image().pixels()[i] & 0xFF, l01.palette()).premultiplied();
                sum[0] += c >> 16 & 0xFF;
                sum[1] += c >> 8 & 0xFF;
                sum[2] += c & 0xFF;
            }
        }
        assertTrue(sum[0] > sum[1] && sum[1] > 2 * sum[2], "explosion orange : " + java.util.Arrays.toString(sum));

        assertTrue(doorSoundsFound >= doorSounds * 0.95, doorSoundsFound + " sons de porte trouves sur " + doorSounds);

        // murs animes et interrupteurs du niveau 01 : ventilateurs (textures 31 a 38),
        // « DOOR SEAL » 0x17 -> 0x16 ; lisibles dans tous les fichiers Walls
        WallTextures w01 = l01.walls();
        assertEquals(List.of(new WallTextures.Animation(31, List.of(31, 32, 33, 34, 35, 36, 37, 38))),
                w01.animations());
        assertEquals(0x16, w01.switchTarget(0x17));
        assertEquals(-1, w01.switchTarget(0x15));
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "Level[0-9][0-9].Walls")) {
            for (Path p : ds) {
                WallTextures wt = new WallTextures(GsFile.read(p));
                for (WallTextures.Animation a : wt.animations()) {
                    for (int t : a.frames()) {
                        assertTrue(wt.exists(t), p + " : image " + t + " du mur anime " + a.texture());
                    }
                }
            }
        }

        // reseau des ascenseurs : chaque ascenseur decrit existe dans son niveau, chaque
        // destination vise un niveau present et un point d'arrivee existant
        assertEquals(List.of(new StageFile.Destination(0x01, 1), new StageFile.Destination(0x03, 0)),
                StageFile.forLevel(dir, "01").destinations(0x01, 1));
        int links = 0;
        for (String stage : List.of("0", "1", "2", "3")) {
            StageFile sf = StageFile.forLevel(dir, stage + "1");
            for (int lv = 0; lv < 0x40; lv++) {
                for (int lift = 0; lift < 4; lift++) {
                    for (StageFile.Destination d : sf.destinations(lv, lift)) {
                        if (d.isEnd()) {
                            continue;
                        }
                        Path target = dir.resolve("Level" + d.levelName() + ".Map");
                        assertTrue(Files.exists(target), "Stage0" + stage + " : " + d);
                        LevelMap tm = new LevelMap(GsFile.read(target));
                        assertTrue(d.arrival() < tm.arrivals().size(), "Stage0" + stage + " : " + d);
                        links++;
                    }
                }
            }
        }
        assertTrue(links > 50, links + " liaisons");

        // cercle a anneaux dans l'executable : un disque d'environ 85 pixels
        ObjectFrames.Frame ring = ExecutableImages.ring(dir.resolve("GeneticSpecies.Exe"));
        assertTrue(ring != null && ring.image().width() > 60, "cercle de l'executable");

        // armes en main : sprites compiles de Winsiz320, en bas de la vue 320x250
        HandWeapons hands = HandWeapons.read(dir);
        assertTrue(hands != null, "Winsiz");
        assertEquals(320, hands.viewWidth());
        int drawn = 0;
        for (int item = 0; item < HandWeapons.ITEMS; item++) {
            for (int f = 0; f < HandWeapons.FRAMES; f++) {
                HandWeapons.Frame fr = hands.frame(item, f);
                if (fr != null) {
                    assertEquals(hands.viewHeight(), fr.top() + fr.image().height(), "arme " + item + " posee en bas");
                    drawn++;
                }
            }
        }
        assertTrue(drawn >= 50, drawn + " images d'armes");
        // police de l'interface : glyphes de 26 lignes, chiffres et icones d'objets
        HudFont font = HudFont.read(dir);
        assertTrue(font != null);
        for (char c : "0123456789abcz".toCharArray()) {
            IndexedImage g = font.glyph(HudFont.glyphOf(c));
            assertTrue(g != null && g.height() == 26, "glyphe " + c);
        }
        assertTrue(font.glyph(HudFont.iconOf(9)) != null, "icone du pistolet");

        // fiches d'armes : le pistolet du soldat (objet 9) fait 40 de degats, 64 munitions
        HandWeapons.Weapon pistol = hands.weapon(9);
        assertEquals(40, pistol.damage());
        assertEquals(64, pistol.ammo());
        assertEquals(18, pistol.delay());
        assertTrue(pistol.range() > 20, "portee " + pistol.range());
        assertTrue(hands.weapon(11).range() < 3, "la hache frappe au contact");
        // corps de depart du niveau 01 : le soldat 0x980, arme 9 (pistolet)
        LevelMap m01 = new LevelMap(GsFile.read(dir.resolve("Level01.Map")));
        assertEquals(0x980, m01.playerBody());
        ObjectFrames o01 = new ObjectFrames(GsFile.read(dir.resolve("Level01.Objects")));
        int weapon = o01.enemyType(m01.playerBody()).word(0x4E);
        assertEquals(9, weapon);
        assertTrue(hands.has(weapon, 0));
        for (String lv : java.util.List.of("01", "11", "21", "25", "38")) {
            Level l = Level.load(dir, lv);
            int w = l.objects().enemyType(l.map().playerBody()).word(0x4E);
            assertTrue(hands.has(w, 0) && hands.has(w, 2), "niveau " + lv + " : arme " + w);
        }

        // graphe de deplacement des ennemis : la matrice des prochains sauts mene toujours
        // a destination, et aucun noeud n'est dans un mur
        for (String lv : java.util.List.of("01", "12", "38")) {
            LevelMap gm = new LevelMap(GsFile.read(dir.resolve("Level" + lv + ".Map")));
            int count = gm.nodeCount();
            assertTrue(count > 20, "niveau " + lv + " : " + count + " noeuds");
            for (int s = 1; s <= count; s += 7) {
                for (int t = 1; t <= count; t += 3) {
                    int cur = s;
                    for (int steps = 0; cur != t && steps < 400; steps++) {
                        cur = gm.nextHop(t, cur);
                        assertTrue(cur != 0, "niveau " + lv + " : pas de saut de " + s + " vers " + t);
                    }
                    assertEquals(t, cur);
                }
                int c = gm.nodeCell(s);
                assertFalse(LevelMap.isSolid(gm.wallCell(c & 0xFF, c >> 8)), "noeud " + s + " dans un mur");
            }
        }

        // ouverture : prologue (4 pages) et titre (10 pages) sans generique, animation CDXL
        Outro foreword = Outro.readIfPresent(dir, "Gs-Foreword.Dat");
        assertEquals(4, foreword.pages().size());
        assertFalse(foreword.hasCredits());
        assertEquals(10, Outro.readIfPresent(dir, "Gs-Intro.Dat").pages().size());
        try (Cdxl anim = Cdxl.open(dir)) {
            assertTrue(anim != null, "GS-Anim*.SPL");
            assertEquals(4214, anim.frameCount());
            Cdxl.Frame f = anim.frame(300);
            assertEquals(275, f.width());
            assertEquals(140, f.height());
            assertEquals(1770, f.audio().length);
            assertEquals(301, f.number());
            Cdxl.Frame last = anim.frame(anim.frameCount() - 1);
            assertEquals(4214, last.number());
        }

        // briefings d'etape : pages 320 x 256 par langue (anglais = 3, francais = 5)
        PictureViewer viewer = PictureViewer.forStage(dir, '1');
        assertTrue(viewer != null, "Viewer1.Pictures");
        java.util.List<PictureViewer.Page> pagesEn = viewer.pages(PictureViewer.languageIndex("English"));
        // le nombre de pages depend de la langue (longueur des traductions) : 2 en anglais, 3 en francais
        assertEquals(2, pagesEn.size());
        assertEquals(320, pagesEn.get(0).image().width());
        assertEquals(3, viewer.pages(PictureViewer.languageIndex("French")).size());
        assertTrue(PictureViewer.forStage(dir, '0') == null, "pas de briefing pour l'etape 0");

        // sequence de fin : 6 pages (la derniere « GAME OVER »), generique sur fond gris
        Path fe = Outro.locate(dir);
        assertTrue(fe != null, "LevelFE.Objects");
        Outro outro = Outro.read(fe);
        assertEquals(6, outro.pages().size());
        for (Outro.Page p : outro.pages()) {
            assertTrue(p.fadeIn() > 100 && p.hold() > 100 && p.fadeOut() > 100, "durees " + p);
        }
        int lit = 0;
        for (byte px : outro.credits().pixels()) {
            lit += px != 0 ? 1 : 0;
        }
        assertTrue(lit > outro.credits().pixels().length / 2, "generique : " + lit + " pixels non nuls");
        assertTrue(new String(outro.music(), 0, 8, java.nio.charset.StandardCharsets.ISO_8859_1).startsWith("CPLX"));
        Tp3Module song = Tp3Module.parse(outro.music());
        assertEquals("gs-game over", song.title());
        assertEquals(25, song.instruments().size());
        int[] commands = new int[16];
        for (int pos = 0; pos < song.length(); pos++) {
            for (Tp3Module.Cell[] line : song.pattern(pos)) {
                for (Tp3Module.Cell c : line) {
                    assertTrue(c.note() >= 0 && c.note() <= 36, "note " + c);
                    assertTrue(c.instrument() <= song.instruments().size(), "instrument " + c);
                    commands[c.command()]++;
                }
            }
        }
        System.out.println("Commandes TP3 de la musique de fin : " + java.util.Arrays.toString(commands));
        Tp3Player player = new Tp3Player(song, 22050);
        short[] pcm = new short[2 * 22050];
        int seconds = 0;
        long energy = 0;
        while (!player.looped() && seconds < 600) {
            player.render(pcm, 22050);
            for (short v : pcm) {
                energy += Math.abs(v);
            }
            seconds++;
        }
        assertTrue(seconds > 150 && seconds < 400, seconds + " s");
        assertTrue(energy / ((long) seconds * pcm.length) > 1000, "musique audible");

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

    /**
     * TrueGenetic.24Bit : 18 tables ; la table 0 a s = 0 est la palette des niveaux, et les
     * tables de sprites associees aux tables Alpha sont lineaires par canal (modele exact).
     */
    @Test
    void tables24Bits() throws IOException {
        String data = System.getProperty("gs.data");
        assumeTrue(data != null, "-Dgs.data non fourni");
        Path dir = Path.of(data);
        TrueColorTables t = TrueColorTables.readIfPresent(dir);
        assumeTrue(t != null, "TrueGenetic.24Bit absent");
        assertEquals(18, t.tableCount());
        Level lv = Level.load(dir, "01");
        for (int v = 0; v < 256; v++) {
            assertEquals(lv.palette().rgb(v), t.rgb(0, 0, v), "couleur " + v);
        }
        // table de feu (entree 10 -> table 24 bits 14) : sortie = P + (1 - alpha) * entree a 1 pres
        assertTrue(lv.alpha().hasTrueColor());
        AlphaTables.Blend b = lv.alpha().fit(10, 0x80, lv.palette());
        for (int v = 0; v < 256; v += 5) {
            int model = (int) Math.round((b.premultiplied() >> 16 & 255) + (1 - b.alpha() / 255.0) * v);
            assertTrue(Math.abs(Math.min(255, model) - t.channel(14, 0x80, v, 0)) <= 1, "v " + v);
        }
    }

    /** Menus de l'executable : menu des terminaux, reglages, touches, positions. */
    @Test
    void menusDuJeu() throws IOException {
        String data = System.getProperty("gs.data");
        assumeTrue(data != null, "-Dgs.data non fourni");
        GameMenus m = GameMenus.readIfPresent(Path.of(data));
        assumeTrue(m != null, "GeneticSpecies.Exe absent");
        GameMenus.Page main = m.page(GameMenus.TERMINAL);
        assertEquals("- genetic species -", main.title());
        assertEquals(List.of("exit to os", "information", "level code", "load saved game", "config settings",
                "engine settings", "disconnect"), main.lines().stream()
                .filter(l -> l.kind() == GameMenus.Kind.ITEM).map(GameMenus.Line::text).toList());
        assertEquals(8.0f, main.lines().get(main.lines().size() - 1).y());      // 1.5 + 6 + 0.5
        GameMenus.Line volume = m.page(11).lines().stream().filter(l -> l.text().equals("volume:")).findFirst().orElseThrow();
        assertEquals(GameMenus.Kind.OPTION, volume.kind());
        assertEquals(6, volume.choices().size());
        assertEquals(GameMenus.Kind.KEY, m.page(59).lines().get(1).kind());
        assertEquals(GameMenus.Kind.INPUT, m.page(GameMenus.PASSWORD).lines().stream()
                .filter(l -> l.kind() != GameMenus.Kind.TEXT).findFirst().orElseThrow().kind());
        assertTrue(m.pageTitled("credits") != null);
        assertTrue(m.keyNames().size() > 100);
    }
}
