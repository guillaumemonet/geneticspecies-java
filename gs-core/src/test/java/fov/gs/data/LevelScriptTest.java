package fov.gs.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Interpreteur des scripts de niveau : enregistrements synthetiques et script du niveau 01. */
class LevelScriptTest {

    /** Monde factice : portes par case, messages et evenements pilotes par le test. */
    static class FakeWorld implements LevelScript.World {
        final Map<Integer, boolean[]> doors = new HashMap<>();   // [verrouillee, ouverte]
        final List<Integer> messages = new ArrayList<>();
        boolean entered;
        int touched = -1;
        int opened = -1;
        int playerCell;
        int body = 3;
        boolean enter;

        @Override public int wallStrip(int cell) { return 0; }
        @Override public void setWallStrip(int cell, int strip) { }
        @Override public int itemInHand() { return 9; }
        @Override public Boolean objectIntact(int cell) { return null; }
        @Override public boolean touchedLockedDoor(int cell) { return cell == touched; }
        @Override public boolean openedDoor(int cell) { return cell == opened; }
        @Override public int body() { return body; }
        @Override public int playerCell() { return playerCell; }
        @Override public int playerAngle() { return 0; }
        @Override public boolean levelEntered() { return entered; }
        @Override public boolean switchUsed() { return false; }
        @Override public int itemEvent() { return 0; }
        @Override public int enemiesAlive() { return 5; }
        @Override public boolean enemyAlive(int id) { return true; }
        @Override public boolean continueHeld() { return enter; }
        @Override public void message(int number, int table) { messages.add(number); }
        @Override public void damagePlayer(int amount) { }
        @Override public void destroyObject(int cell) { }
        @Override public void commandEnemy(int id, int order) { }
        @Override public void commandBody(int body, int order) { }
        @Override public void startAmbient(int cell, int sound) { }
        @Override public void stopAmbient(int cell) { }
        @Override public void checkpoint() { }
        @Override public int shadeStart() { return 0; }
        @Override public void setShadeStart(int d0) { }
        @Override public void animateObject(int cell, boolean run) { }
        @Override public void playSound(int sound) { }
        @Override public void cdTrack(int track) { }
        @Override public void triggerObject(int cell) { }
        @Override public int ticks() { return 1; }
        @Override public void unsupported(int code, int a, int b) { }
        @Override public void setShadeTable(int entry) { }
        @Override public void setTouchEffect(int cell, int value) { }
        @Override public void showTimer(int value, int colour) { }
        @Override public void removeHeldItem() { }
        @Override public void stopPlayer() { }

        @Override
        public LevelScript.Door door(int cell) {
            boolean[] st = doors.computeIfAbsent(cell, k -> new boolean[2]);
            return new LevelScript.Door() {
                @Override public boolean locked() { return st[0]; }
                @Override public void setLocked(boolean l) { st[0] = l; }
                @Override public boolean destroyed() { return false; }
                @Override public boolean open() { return st[1]; }
                @Override public void startOpening() { st[1] = true; }
                @Override public void startClosing() { st[1] = false; }
            };
        }
    }

    private static byte[] rec(int... v) {
        byte[] out = new byte[v.length / 5 * 8];
        for (int i = 0; i < v.length / 5; i++) {
            out[i * 8] = (byte) v[i * 5];
            out[i * 8 + 3] = (byte) v[i * 5 + 1];
            out[i * 8 + 4] = (byte) (v[i * 5 + 2] >> 8);
            out[i * 8 + 5] = (byte) v[i * 5 + 2];
            out[i * 8 + 6] = (byte) (v[i * 5 + 3] >> 8);
            out[i * 8 + 7] = (byte) v[i * 5 + 3];
        }
        return out;
    }

    @Test
    void blocsConditionsEtUsageUnique() {
        // bloc 1 : a l'entree, verrouiller la porte 100 ; usage unique
        // bloc 2 : si le joueur bute sur 100 et a le corps 3 : message 7 ; sinon message 8
        byte[] s = rec(
                2, 0, 0, 0, 0,
                3, 10, 0, 0, 0,
                7, 2, 100, 0, 0,
                7, 6, 0, 0, 0,
                6, 0, 0, 0, 0,
                2, 0, 0, 0, 0,
                3, 4, 100, 1, 0,
                3, 5, 0, 3, 0,
                7, 5, 7, 0, 0,
                5, 0, 0, 0, 0,
                7, 5, 8, 0, 0,
                6, 0, 0, 0, 0,
                1, 0, 0, 0, 0);
        LevelScript ls = new LevelScript(s, new int[10], new long[1]);
        FakeWorld w = new FakeWorld();
        w.entered = true;
        ls.run(w);
        assertTrue(w.doors.get(100)[0], "porte verrouillee a l'entree");
        assertEquals(List.of(8), w.messages);
        w.doors.get(100)[0] = false;                 // deverrouillee a la main
        w.messages.clear();
        ls.run(w);                                   // bloc 1 a usage unique : ne reverrouille pas
        assertFalse(w.doors.get(100)[0]);
        w.touched = 100;
        ls.run(w);
        assertEquals(List.of(8, 7), w.messages);
    }

    @Test
    void porteOuverteOuVerrouillee() {
        // condition 4 ($51270) : b = 0 porte ouverte par le joueur, b = 1 porte restee fermee
        byte[] s = rec(
                2, 0, 0, 0, 0,
                3, 4, 100, 0, 0,
                7, 5, 1, 0, 0,
                6, 0, 0, 0, 0,
                2, 0, 0, 0, 0,
                3, 4, 100, 1, 0,
                7, 5, 2, 0, 0,
                6, 0, 0, 0, 0,
                1, 0, 0, 0, 0);
        LevelScript ls = new LevelScript(s, new int[10], new long[1]);
        FakeWorld w = new FakeWorld();
        w.touched = 100;
        ls.run(w);
        assertEquals(List.of(2), w.messages);
        w.touched = -1;
        w.opened = 100;
        ls.run(w);
        assertEquals(List.of(2, 1), w.messages);
    }

    @Test
    void attenteAvecMinuterie() {
        // tant que la minuterie du bloc est positive : message 1 et minuterie - 1 ; puis message 2
        byte[] s = rec(
                2, 0, 0, 0, 0,
                7, 14, 0, 2, 0,
                8, 8, 0, 0, 0,
                7, 5, 1, 0, 0,
                7, 15, 0, 0xFFFF, 0,
                9, 0, 0, 0, 0,
                7, 5, 2, 0, 0,
                7, 6, 0, 0, 0,
                6, 0, 0, 0, 0,
                1, 0, 0, 0, 0);
        LevelScript ls = new LevelScript(s, new int[10], new long[1]);
        FakeWorld w = new FakeWorld();
        for (int i = 0; i < 6; i++) {
            ls.run(w);
        }
        assertEquals(List.of(1, 1, 1, 2), w.messages);
    }

    @Test
    void niveau01() throws IOException {
        String data = System.getProperty("gs.data");
        assumeTrue(data != null, "-Dgs.data non fourni");
        Path dir = Path.of(data);
        assumeTrue(Files.isDirectory(dir));
        StageFile stage = StageFile.forLevel(dir, "01");
        LevelScript ls = new LevelScript(stage.levelScript(0x01), new int[10], new long[1]);
        FakeWorld w = new FakeWorld();
        w.entered = true;
        ls.run(w);
        w.entered = false;
        long locked = w.doors.values().stream().filter(st -> st[0]).count();
        assertEquals(8, locked, "les 8 portes verrouillees a l'entree : " + w.doors.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()[0]).toList());
        assertTrue(w.doors.get(1896)[0]);
        // briefing de mission affiche jusqu'a Entree ; le cache-cache (message 103) demande
        // en plus la variable V9 = 1707, posee par un autre script
        w.messages.clear();
        ls.run(w);
        assertTrue(w.messages.contains(118), "messages " + w.messages);
        assertTrue(stage.message(118).startsWith("mission:"), stage.message(118));
        assertTrue(stage.message(103).replace('\n', ' ').startsWith("you've activated a secret puzzle"),
                stage.message(103));
        // briefing : la porte de depart 1896 s'ouvre une fois Entree pressee puis relachee
        assertTrue(w.doors.get(1896)[0]);
        w.touched = -1;
        w.enter = true;
        ls.run(w);
        assertTrue(w.doors.get(1896)[0], "toujours verrouillee tant qu'Entree est tenue");
        w.enter = false;
        ls.run(w);
        assertFalse(w.doors.get(1896)[0], "deverrouillee apres le briefing");
        assertTrue(w.doors.get(1896)[1], "et ouverte");
    }

    /**
     * Les 19 niveaux se chargent, et leurs scripts (niveau et etape) tournent 300 images
     * sans action ni condition non reproduite.
     */
    @Test
    void tousLesNiveaux() throws IOException {
        String data = System.getProperty("gs.data");
        assumeTrue(data != null, "-Dgs.data non fourni");
        Path dir = Path.of(data);
        assumeTrue(Files.isDirectory(dir));
        List<String> levels = new ArrayList<>();
        try (var files = Files.list(dir)) {
            files.map(f -> f.getFileName().toString()).filter(n -> n.matches("Level[0-9][0-9][.]Map")).sorted()
                    .forEach(n -> levels.add(n.substring(5, 7)));
        }
        assertEquals(19, levels.size(), "niveaux " + levels);
        List<String> missing = new ArrayList<>();
        for (String n : levels) {
            Level lv = Level.load(dir, n);
            assertTrue(lv.map().placements().size() > 0, n);
            StageFile stage = StageFile.forLevel(dir, n);
            int[] vars = new int[LevelScript.VARIABLES];
            long[] longVar = new long[1];
            byte[] own = stage.levelScript(Integer.parseInt(n, 16));
            byte[] common = stage.stageScript();
            LevelScript a = own == null ? null : new LevelScript(own, vars, longVar);
            LevelScript b = common == null ? null : new LevelScript(common, vars, longVar);
            FakeWorld w = new FakeWorld() {
                @Override
                public void unsupported(int code, int x, int y) {
                    missing.add(n + ":" + code);
                }
            };
            for (int f = 0; f < 300; f++) {
                w.entered = f == 0;
                w.enter = f % 40 == 20;
                if (a != null) {
                    a.run(w);
                }
                if (b != null) {
                    b.run(w);
                }
            }
        }
        assertTrue(missing.isEmpty(), "non reproduites : " + missing);
    }
}
