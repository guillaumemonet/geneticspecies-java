package fov.gs.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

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
        return n >= EXPLODE_FIRST && n < EXPLODE_END && explode != null ? explode : objects;
    }

    /** Numero local de l'image {@code n} dans {@link #spritesFor(int)}. */
    public int spriteIndex(int n) {
        return n >= EXPLODE_FIRST && n < EXPLODE_END && explode != null ? n - EXPLODE_FIRST : n;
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
