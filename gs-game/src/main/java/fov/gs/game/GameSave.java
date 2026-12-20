package fov.gs.game;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * Sauvegarde de partie, ecrite dans le dossier de l'utilisateur (jamais de donnees du
 * jeu : seulement l'etat de la partie). Le jeu d'origine ecrit S:Genetic.SavedGame aux
 * points de controle de ses scripts (action 23, $51E84) : niveau, fiches d'armes, etats
 * des niveaux, corps incarne, variables des scripts.
 */
public final class GameSave {

    /** Etat garde d'un niveau : scene et script. */
    record LevelMemory(LevelScene.State scene, byte[] script) {
    }

    String level;
    float x;
    float z;
    float yaw;
    int health;
    int energy;
    int body;
    int bodyWeapon;
    long bodyItems;
    int selected;
    final List<Integer> inventory = new ArrayList<>();
    final Map<Integer, Integer> ammo = new HashMap<>();
    int[] vars = new int[fov.gs.data.LevelScript.VARIABLES];
    long longVar;
    final Map<String, LevelMemory> levels = new HashMap<>();
    final Map<String, byte[]> stages = new HashMap<>();

    /**
     * Dossier des sauvegardes et des preferences : {@code gs.home} (Android : stockage de
     * l'appli), sinon ~/.genetic-species-java.
     */
    public static Path home() {
        String h = System.getProperty("gs.home");
        return h != null ? Path.of(h) : Path.of(System.getProperty("user.home"), ".genetic-species-java");
    }

    public static Path defaultFile() {
        return GameSave.home().resolve("partie.properties");
    }

    void write(Path file) throws IOException {
        Properties p = new Properties();
        p.setProperty("niveau", level);
        p.setProperty("position", x + "," + z + "," + yaw);
        p.setProperty("sante", Integer.toString(health));
        p.setProperty("energie", Integer.toString(energy));
        p.setProperty("corps", body + "," + bodyWeapon + "," + bodyItems);
        p.setProperty("main", Integer.toString(selected));
        p.setProperty("inventaire", join(inventory));
        p.setProperty("munitions", ammo.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue())
                .collect(Collectors.joining(",")));
        p.setProperty("variables", java.util.Arrays.stream(vars).mapToObj(Integer::toString)
                .collect(Collectors.joining(",")) + ";" + longVar);
        for (Map.Entry<String, LevelMemory> e : levels.entrySet()) {
            String k = "niveau." + e.getKey() + ".";
            LevelScene.State s = e.getValue().scene();
            p.setProperty(k + "verrouillees", join(s.locked()));
            p.setProperty(k + "deverrouillees", join(s.unlocked()));
            p.setProperty(k + "detruits", join(s.destroyed()));
            p.setProperty(k + "ramasses", join(s.taken()));
            p.setProperty(k + "murs", s.strips().entrySet().stream().map(m -> m.getKey() + ":" + m.getValue())
                    .collect(Collectors.joining(",")));
            if (s.touch() != null) {
                p.setProperty(k + "contacts", s.touch().entrySet().stream().map(m -> m.getKey() + ":" + m.getValue())
                        .collect(Collectors.joining(",")));
            }
            if (s.dropped() != null) {
                p.setProperty(k + "poses", s.dropped().stream().map(d -> (int) d[0] + ":" + d[1] + ":" + d[2])
                        .collect(Collectors.joining(",")));
            }
            if (s.orders() != null) {
                p.setProperty(k + "ordres", s.orders().entrySet().stream().map(m -> m.getKey() + ":" + m.getValue())
                        .collect(Collectors.joining(",")));
            }
            if (e.getValue().script() != null) {
                p.setProperty(k + "script", Base64.getEncoder().encodeToString(e.getValue().script()));
            }
        }
        for (Map.Entry<String, byte[]> e : stages.entrySet()) {
            p.setProperty("etape." + e.getKey() + ".script", Base64.getEncoder().encodeToString(e.getValue()));
        }
        Files.createDirectories(file.getParent());
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            p.store(w, "Genetic Species (moteur Java) - partie sauvegardee");
        }
    }

    static GameSave read(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        GameSave g = new GameSave();
        g.level = p.getProperty("niveau");
        String[] pos = p.getProperty("position", "0,0,0").split(",");
        g.x = Float.parseFloat(pos[0]);
        g.z = Float.parseFloat(pos[1]);
        g.yaw = Float.parseFloat(pos[2]);
        g.health = Integer.parseInt(p.getProperty("sante", "1"));
        g.energy = Integer.parseInt(p.getProperty("energie", "0"));
        String[] b = p.getProperty("corps", "0,-1,4294967295").split(",");
        g.body = Integer.parseInt(b[0]);
        g.bodyWeapon = Integer.parseInt(b[1]);
        g.bodyItems = Long.parseLong(b[2]);
        g.selected = Integer.parseInt(p.getProperty("main", "0"));
        g.inventory.addAll(ints(p.getProperty("inventaire", "")));
        g.ammo.putAll(pairs(p.getProperty("munitions", "")));
        String[] v = p.getProperty("variables", ";0").split(";");
        List<Integer> vs = ints(v[0]);
        for (int i = 0; i < Math.min(vs.size(), g.vars.length); i++) {
            g.vars[i] = vs.get(i);
        }
        g.longVar = v.length > 1 ? Long.parseLong(v[1]) : 0;
        for (String name : p.stringPropertyNames()) {
            if (name.startsWith("niveau.") && name.endsWith(".verrouillees")) {
                String lv = name.substring(7, name.length() - ".verrouillees".length());
                String k = "niveau." + lv + ".";
                LevelScene.State s = new LevelScene.State(new HashSet<>(ints(p.getProperty(k + "verrouillees"))),
                        new HashSet<>(ints(p.getProperty(k + "deverrouillees", ""))),
                        new HashSet<>(ints(p.getProperty(k + "detruits", ""))),
                        new HashSet<>(ints(p.getProperty(k + "ramasses", ""))),
                        pairs(p.getProperty(k + "murs", "")), pairs(p.getProperty(k + "contacts", "")),
                        dropped(p.getProperty(k + "poses", "")), pairs(p.getProperty(k + "ordres", "")));
                String script = p.getProperty(k + "script");
                g.levels.put(lv, new LevelMemory(s, script == null ? null : Base64.getDecoder().decode(script)));
            } else if (name.startsWith("etape.")) {
                g.stages.put(name.substring(6, name.length() - ".script".length()),
                        Base64.getDecoder().decode(p.getProperty(name)));
            }
        }
        return g;
    }

    private static String join(java.util.Collection<Integer> c) {
        return c.stream().map(Object::toString).collect(Collectors.joining(","));
    }

    private static List<Integer> ints(String s) {
        List<Integer> out = new ArrayList<>();
        if (s != null && !s.isBlank()) {
            for (String t : s.split(",")) {
                out.add(Integer.parseInt(t.trim()));
            }
        }
        return out;
    }

    /** Objets poses : « type:x:z » separes par des virgules. */
    private static List<float[]> dropped(String s) {
        List<float[]> out = new java.util.ArrayList<>();
        if (s != null && !s.isBlank()) {
            for (String t : s.split(",")) {
                String[] v = t.split(":");
                out.add(new float[]{Integer.parseInt(v[0].trim()), Float.parseFloat(v[1]), Float.parseFloat(v[2])});
            }
        }
        return out;
    }

    private static Map<Integer, Integer> pairs(String s) {
        Map<Integer, Integer> out = new HashMap<>();
        if (s != null && !s.isBlank()) {
            for (String t : s.split(",")) {
                String[] kv = t.split(":");
                out.put(Integer.parseInt(kv[0].trim()), Integer.parseInt(kv[1].trim()));
            }
        }
        return out;
    }
}
