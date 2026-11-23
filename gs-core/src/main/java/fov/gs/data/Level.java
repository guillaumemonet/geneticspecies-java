package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Un niveau pret a l'emploi : plan, palette et ressources, lus en memoire depuis le
 * dossier {@code GeneticSpecies} du joueur. Les fichiers qu'un niveau emprunte a un autre
 * (voir {@link LevelMap#borrowedLevel}) sont resolus comme le fait le jeu.
 *
 * <p>Rien n'est ecrit sur disque : c'est le point d'entree du moteur.
 */
public final class Level {

    private final String number;
    private final LevelMap map;
    private final Palette palette;
    private final WallTextures walls;
    private final FloorTextures floors;
    private final ObjectFrames objects;
    private final SampleBank samples;
    private final AlphaTables alpha;
    private ObjectFrames explode;

    private Level(String number, LevelMap map, WallTextures walls, FloorTextures floors, ObjectFrames objects,
            SampleBank samples, AlphaTables alpha) {
        this.number = number;
        this.map = map;
        this.palette = map.palette();
        this.walls = walls;
        this.floors = floors;
        this.objects = objects;
        this.samples = samples;
        this.alpha = alpha;
    }

    /**
     * @param dataDir dossier contenant les {@code LevelNN.*}
     * @param number  numero sur deux chiffres, ex. "01"
     */
    public static Level load(Path dataDir, String number) throws IOException {
        Path mapPath = dataDir.resolve("Level" + number + ".Map");
        if (!Files.exists(mapPath)) {
            throw new IOException("Fichier introuvable : " + mapPath.toAbsolutePath()
                    + " (pointer le dossier GeneticSpecies des archives Aminet)");
        }
        LevelMap map = new LevelMap(GsFile.read(mapPath));
        Level level = new Level(number, map,
                new WallTextures(borrowed(dataDir, map, LevelMap.Borrowed.WALLS, "Walls")),
                new FloorTextures(borrowed(dataDir, map, LevelMap.Borrowed.FLOORS, "Floors")),
                new ObjectFrames(borrowed(dataDir, map, LevelMap.Borrowed.OBJECTS, "Objects")),
                new SampleBank(borrowed(dataDir, map, LevelMap.Borrowed.SAMPLES, "Samples")),
                new AlphaTables(borrowed(dataDir, map, LevelMap.Borrowed.ALPHA, "Alpha")));
        level.alpha.setTrueColor(trueColor(dataDir));
        level.dataDir = dataDir;
        Path explodePath = dataDir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.EXPLODE) + ".Explode");
        if (Files.exists(explodePath)) {
            level.explode = new ObjectFrames(GsFile.read(explodePath));
        }
        return level;
    }

    private static Path trueColorDir;
    private static TrueColorTables trueColor;

    /** TrueGenetic.24Bit, lu une fois par dossier (4,7 Mo) ; null s'il manque ou s'il est illisible. */
    private static synchronized TrueColorTables trueColor(Path dataDir) {
        Path dir = dataDir.toAbsolutePath().normalize();
        if (!dir.equals(trueColorDir)) {
            trueColorDir = dir;
            try {
                trueColor = TrueColorTables.readIfPresent(dir);
            } catch (IOException | GsFormatException e) {
                trueColor = null;
            }
        }
        return trueColor;
    }

    /** Projectiles et explosions (LevelNN.Explode emprunte) ; null s'il manque. */
    public ObjectFrames explode() {
        return explode;
    }

    /**
     * Fichier d'images qui porte le numero {@code n} : les numeros 0x100 a 0x8FF sont les
     * entrees 0 a 0x7FF de Explode, que le jeu recopie dans la table d'Objects ($5E208).
     */
    public ObjectFrames spritesFor(int n) {
        ObjectFrames f = n >= EXPLODE_FIRST && n < EXPLODE_END ? explodeFor((n - EXPLODE_FIRST) / 64) : null;
        return f != null ? f : objects;
    }

    /** Numero local de l'image {@code n} dans {@link #spritesFor(int)}. */
    public int spriteIndex(int n) {
        return n >= EXPLODE_FIRST && n < EXPLODE_END && explodeFor((n - EXPLODE_FIRST) / 64) != null
                ? n - EXPLODE_FIRST : n;
    }

    /**
     * Explode qui porte le bloc de 64 images {@code block} (projectile de l'arme n = bloc n).
     * Le jeu ne charge que l'Explode du niveau : une arme dont le projectile n'y figure pas
     * ne tire pas ($53BAC). Le moteur prend alors le bloc dans un autre LevelNN.Explode,
     * pour les armes rapportees d'un autre niveau ou donnees par « give all ».
     */
    private synchronized ObjectFrames explodeFor(int block) {
        if (explodeFallback.containsKey(block)) {
            return explodeFallback.get(block);
        }
        ObjectFrames f = explode != null && hasBlock(explode, block) ? explode : null;
        if (f == null && explode != null) {
            for (ObjectFrames other : allExplodes(dataDir)) {
                if (hasBlock(other, block)) {
                    f = other;
                    break;
                }
            }
        }
        if (f == null) {
            f = explode;
        }
        explodeFallback.put(block, f);
        return f;
    }

    private final Map<Integer, ObjectFrames> explodeFallback = new HashMap<>();
    private Path dataDir;
    private static final Map<Path, List<ObjectFrames>> ALL_EXPLODES = new HashMap<>();

    private static boolean hasBlock(ObjectFrames of, int block) {
        try {
            return of.descriptor(block * 64) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Tous les LevelNN.Explode du dossier, lus une fois. */
    private static synchronized List<ObjectFrames> allExplodes(Path dir) {
        if (dir == null) {
            return List.of();
        }
        return ALL_EXPLODES.computeIfAbsent(dir.toAbsolutePath().normalize(), d -> {
            List<ObjectFrames> list = new ArrayList<>();
            try (var files = Files.list(d)) {
                for (Path p : files.filter(f -> f.getFileName().toString().endsWith(".Explode")).sorted().toList()) {
                    try {
                        list.add(new ObjectFrames(GsFile.read(p)));
                    } catch (IOException | RuntimeException e) {
                        // fichier illisible : ignore
                    }
                }
            } catch (IOException e) {
                // dossier illisible : pas de secours
            }
            return list;
        });
    }

    /** Premiere image de Explode dans la numerotation d'Objects ; projectile de l'arme n = 0x100 + 64 n. */
    public static final int EXPLODE_FIRST = 0x100;
    private static final int EXPLODE_END = 0x900;

    private static GsFile borrowed(Path dir, LevelMap map, LevelMap.Borrowed kind, String ext) throws IOException {
        Path p = dir.resolve("Level" + map.borrowedLevel(kind) + "." + ext);
        if (!Files.exists(p)) {
            throw new IOException("Fichier introuvable : " + p.toAbsolutePath() + " (" + kind.name().toLowerCase(Locale.ROOT)
                    + " du niveau)");
        }
        return GsFile.read(p);
    }

    public String number() {
        return number;
    }

    public LevelMap map() {
        return map;
    }

    public Palette palette() {
        return palette;
    }

    public WallTextures walls() {
        return walls;
    }

    public FloorTextures floors() {
        return floors;
    }

    public ObjectFrames objects() {
        return objects;
    }

    public SampleBank samples() {
        return samples;
    }

    public AlphaTables alpha() {
        return alpha;
    }
}
