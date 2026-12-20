package fov.gs.game;

import fov.gs.engine.asset.AssetManager;
import fov.gs.engine.material.Material;
import fov.gs.engine.material.RenderState;
import fov.gs.engine.math.ColorRGBA;
import fov.gs.engine.math.FastMath;
import fov.gs.engine.math.Vector3f;
import fov.gs.engine.renderer.Camera;
import fov.gs.engine.renderer.RenderManager;
import fov.gs.engine.renderer.ViewPort;
import fov.gs.engine.renderer.queue.RenderQueue;
import fov.gs.engine.scene.Geometry;
import fov.gs.engine.scene.Mesh;
import fov.gs.engine.scene.Node;
import fov.gs.engine.scene.VertexBuffer;
import fov.gs.engine.scene.control.AbstractControl;
import fov.gs.engine.scene.control.BillboardControl;
import fov.gs.engine.scene.shape.Quad;
import fov.gs.engine.texture.Texture2D;
import fov.gs.engine.util.BufferUtils;
import fov.gs.data.FloorTextures;
import fov.gs.data.GsFormatException;
import fov.gs.data.IndexedImage;
import fov.gs.data.Level;
import fov.gs.data.LevelMap;
import fov.gs.data.ObjectFrames;
import fov.gs.data.WallTextures;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Construit la scene jME d'un niveau, directement depuis les donnees decodees.
 *
 * <p>Echelle : une cellule = 1 unite = 32 texels (une bande de mur fait 32 colonnes).
 * Texels carres : une texture murale de 128 pixels de haut donne des murs de
 * {@link #WALL_HEIGHT} unites, et les sprites ont la meme densite. X = colonne de la
 * grille, Z = rangee, Y vers le haut.
 */
final class LevelScene {

    static final float TEXELS_PER_UNIT = 32f;
    static final float WALL_HEIGHT = WallTextures.SIZE / TEXELS_PER_UNIT;
    /**
     * Yeux a mi-hauteur : convention des moteurs a lancer de rayons a murs de hauteur
     * unique (horizon au milieu de l'ecran). A confirmer dans le code du jeu.
     */
    static final float EYE_HEIGHT = WALL_HEIGHT / 2f;
    static final float FLOOR_CELLS_PER_TEXTURE = FloorTextures.SIZE / TEXELS_PER_UNIT;
    /** Le minuteur des animations de sol compte, par hypothese, en 1/50 s. */
    static final float TICKS_PER_SECOND = 50f;
    /** Cadence des animations d'objets au repos (non trouvee dans les donnees). */
    static final float IDLE_FPS = 10f;

    private final Level level;
    private final AssetManager assets;
    private int wallFaces;
    private int objects;
    private int invisibleObjects;
    private int missingObjects;
    private int enemies;
    private int panels;
    private int animatedWalls;
    private int floorZones;
    /** Cadence des murs animes (non trouvee dans le jeu : une image tous les 4 ticks). */
    static final float WALL_ANIM_FPS = TICKS_PER_SECOND / 4f;
    private final List<Door> doors = new ArrayList<>();
    /** Cases bloquees par les objets solides (bit 3 de l'octet +0x25 de leur fiche). */
    private final Map<Integer, Integer> solidCells = new HashMap<>();
    /** Duree pendant laquelle une porte reste ouverte (non trouvee dans le jeu). */
    static final float DOOR_OPEN_SECONDS = 4f;
    private Sounds sounds;
    /** Cadence d'ouverture des portes : une image tous les 4 ticks (hypothese). */
    static final float DOOR_FPS = TICKS_PER_SECOND / 4f;
    private final Map<Integer, Material> spriteMaterials = new HashMap<>();
    private final Map<Integer, float[]> spriteSizes = new HashMap<>();

    LevelScene(Level level, AssetManager assets) {
        this.level = level;
        this.assets = assets;
        // meme condition que le post-traitement de Main (gs.shade) : sans filtre, pas de verre
        this.glass = level.alpha().hasTrueColor() && !"off".equals(System.getProperty("gs.shade"));
    }

    Node build() {
        Node root = new Node("Level" + level.number());
        Node wallNode = walls();
        root.attachChild(wallNode);
        if (level.map().reflectiveFloor()) {
            root.attachChild(reflection(wallNode));
        }
        root.attachChild(floorAndCeiling());
        root.attachChild(sprites());
        initTouchEffects();
        return root;
    }

    String stats() {
        return wallFaces + " faces de mur (" + animatedWalls + " textures animees), " + floorZones
                + " variantes de sol, " + objects + " objets visibles, " + invisibleObjects
                + " invisibles (declencheurs), " + panels + " portes et panneaux, " + enemies + " ennemis"
                + (missingObjects > 0 ? ", " + missingObjects + " objets non affiches" : "");
    }

    /** Depart du joueur lu dans l'en-tete du niveau. */
    Vector3f startPosition() {
        LevelMap.Start s = level.map().playerStart();
        return new Vector3f(s.x() / (float) LevelMap.CELL_UNITS, EYE_HEIGHT, s.z() / (float) LevelMap.CELL_UNITS);
    }

    float startYaw() {
        return yawDegrees(level.map().playerStart().angle());
    }

    /**
     * Cap jME (degres, 0 = +Z) d'un angle du jeu : 0 = +X, quart de tour (384) = +Z.
     * Verifie : avec cette convention, le joueur a au moins 7 cellules libres devant lui
     * au depart des 19 niveaux, contre 2 ou 3 pour les autres conventions.
     */
    static float yawDegrees(int angle) {
        return 90f - angle * 360f / LevelMap.FULL_TURN;
    }

    /** Direction (x, z) d'un angle du jeu. */
    static Vector3f direction(int angle) {
        float t = angle * FastMath.TWO_PI / LevelMap.FULL_TURN;
        return new Vector3f(FastMath.cos(t), 0, FastMath.sin(t));
    }

    // ---------------------------------------------------------------- murs

    private Node walls() {
        LevelMap map = level.map();
        WallTextures wt = level.walls();
        Map<Integer, MeshBuilder> byTexture = new HashMap<>();
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}; // nord, sud, ouest, est
        Map<Integer, Switch> switchOfCell = groupSwitches(map, wt);
        Map<Integer, ScriptWall> scriptOfCell = new HashMap<>();
        for (int z = 0; z < LevelMap.HEIGHT; z++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                int cell = map.wallCell(x, z);
                if (!LevelMap.isSolid(cell)) {
                    continue;
                }
                int strip = LevelMap.wallStrip(cell);
                int tex = strip / WallTextures.STRIPS_PER_TEXTURE;
                if (!wt.exists(tex)) {
                    continue;
                }
                // la bande k occupe [96 - 32k, 128 - 32k] dans la texture remise a l'endroit
                int k = strip % WallTextures.STRIPS_PER_TEXTURE;
                float u1 = (WallTextures.SIZE - WallTextures.STRIP_COLUMNS * k) / (float) WallTextures.SIZE;
                float u0 = u1 - WallTextures.STRIP_COLUMNS / (float) WallTextures.SIZE;
                for (int[] d : dirs) {
                    int nx = x + d[0];
                    int nz = z + d[1];
                    if (nx < 0 || nz < 0 || nx >= LevelMap.WIDTH || nz >= LevelMap.HEIGHT) {
                        continue;
                    }
                    if (LevelMap.isSolid(map.wallCell(nx, nz))) {
                        continue;
                    }
                    Switch sw = switchOfCell.get(z * LevelMap.WIDTH + x);
                    if (sw == null && scriptCells.contains(z * LevelMap.WIDTH + x)) {
                        scriptOfCell.computeIfAbsent(z * LevelMap.WIDTH + x, c -> new ScriptWall()).faces.add(d);
                        wallFaces++;
                        continue;
                    }
                    addWallFace(sw != null ? sw.mesh : byTexture.computeIfAbsent(tex, t -> new MeshBuilder()),
                            x, z, d, u0, u1);
                    wallFaces++;
                }
            }
        }
        Map<Integer, List<Integer>> anims = new HashMap<>();
        for (WallTextures.Animation a : wt.animations()) {
            anims.put(a.texture(), a.frames());
        }
        wallAnims = anims;
        Node node = new Node("murs");
        for (Map.Entry<Integer, MeshBuilder> e : byTexture.entrySet()) {
            Geometry g = new Geometry("mur" + e.getKey(), e.getValue().build());
            g.setMaterial(wallMaterial(e.getKey()));
            if (animateWall(g, e.getKey())) {
                animatedWalls++;
            }
            node.attachChild(g);
        }
        for (Map.Entry<Integer, ScriptWall> e : scriptOfCell.entrySet()) {
            ScriptWall sw = e.getValue();
            sw.geometry = new Geometry("mur de script " + Integer.toHexString(e.getKey()));
            drawScriptWall(sw, e.getKey(), wallStripAt(e.getKey()));
            node.attachChild(sw.geometry);
        }
        scriptWalls.putAll(scriptOfCell);
        for (Switch sw : new java.util.LinkedHashSet<>(switchOfCell.values())) {
            sw.geometry = new Geometry("interrupteur" + sw.texture, sw.mesh.build());
            sw.geometry.setMaterial(wallMaterial(sw.texture));
            node.attachChild(sw.geometry);
            switches.add(sw);
        }
        return node;
    }

    /** Murs animes (ventilateurs...) : une image par periode, cadence supposee. */
    private boolean animateWall(Geometry g, int texture) {
        List<Integer> frames = wallAnims.get(texture);
        if (frames == null) {
            return false;
        }
        List<Material> mats = new ArrayList<>();
        for (int t : frames) {
            mats.add(wallMaterial(t));
        }
        g.addControl(new FrameCycler(mats, 1f / WALL_ANIM_FPS));
        return true;
    }

    private Map<Integer, List<Integer>> wallAnims = Map.of();
    /** Cases dont les scripts changent la bande murale (action 12, $51BD8). */
    private java.util.Set<Integer> scriptCells = java.util.Set.of();
    private final Map<Integer, ScriptWall> scriptWalls = new HashMap<>();

    /** Mur change par un script : une geometrie par case, refaite a chaque changement de bande. */
    private static final class ScriptWall {
        final List<int[]> faces = new ArrayList<>();
        Geometry geometry;
    }

    /** A appeler avant {@link #build} : ces cases ont leur propre geometrie. */
    void setScriptCells(java.util.Set<Integer> cells) {
        scriptCells = cells;
    }

    private void drawScriptWall(ScriptWall sw, int cell, int strip) {
        int k = strip % WallTextures.STRIPS_PER_TEXTURE;
        int tex = strip / WallTextures.STRIPS_PER_TEXTURE;
        float u1 = (WallTextures.SIZE - WallTextures.STRIP_COLUMNS * k) / (float) WallTextures.SIZE;
        float u0 = u1 - WallTextures.STRIP_COLUMNS / (float) WallTextures.SIZE;
        MeshBuilder mb = new MeshBuilder();
        for (int[] d : sw.faces) {
            addWallFace(mb, cell % LevelMap.WIDTH, cell / LevelMap.WIDTH, d, u0, u1);
        }
        sw.geometry.setMesh(mb.build());
        sw.geometry.removeControl(FrameCycler.class);
        sw.geometry.setMaterial(wallMaterial(tex));
        animateWall(sw.geometry, tex);
    }

    /**
     * Interrupteur mural : groupe de cellules contigues portant une texture qui a une
     * bascule dans Walls (entree 256). L'actionner remplace la texture du groupe ($52CE8 :
     * le jeu cherche les 4 cellules voisines de meme texture et garde le numero de bande).
     */
    static final class Switch {
        int texture;
        final List<Integer> cells = new ArrayList<>();
        final MeshBuilder mesh = new MeshBuilder();
        Geometry geometry;
        Vector3f center;
    }

    private Map<Integer, Switch> groupSwitches(LevelMap map, WallTextures wt) {
        Map<Integer, Switch> out = new HashMap<>();
        for (int z = 0; z < LevelMap.HEIGHT; z++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                int key = z * LevelMap.WIDTH + x;
                if (out.containsKey(key) || !map.isVisibleWall(x, z)) {
                    continue;
                }
                int tex = LevelMap.wallStrip(map.wallCell(x, z)) / WallTextures.STRIPS_PER_TEXTURE;
                if (wt.switchTarget(tex) < 0 || !wt.exists(wt.switchTarget(tex))) {
                    continue;
                }
                Switch sw = new Switch();
                sw.texture = tex;
                java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
                queue.add(key);
                out.put(key, sw);
                float cx = 0;
                float cz = 0;
                while (!queue.isEmpty()) {
                    int k = queue.poll();
                    sw.cells.add(k);
                    int kx = k % LevelMap.WIDTH;
                    int kz = k / LevelMap.WIDTH;
                    cx += kx + 0.5f;
                    cz += kz + 0.5f;
                    int[][] nb = {{kx - 1, kz}, {kx + 1, kz}, {kx, kz - 1}, {kx, kz + 1}};
                    for (int[] n : nb) {
                        if (n[0] < 0 || n[1] < 0 || n[0] >= LevelMap.WIDTH || n[1] >= LevelMap.HEIGHT) {
                            continue;
                        }
                        int nk = n[1] * LevelMap.WIDTH + n[0];
                        if (!out.containsKey(nk) && map.isVisibleWall(n[0], n[1])
                                && LevelMap.wallStrip(map.wallCell(n[0], n[1])) / WallTextures.STRIPS_PER_TEXTURE == tex) {
                            out.put(nk, sw);
                            queue.add(nk);
                        }
                    }
                }
                sw.center = new Vector3f(cx / sw.cells.size(), WALL_HEIGHT / 2, cz / sw.cells.size());
            }
        }
        return out;
    }

    /**
     * Actionne l'interrupteur le plus proche a moins de {@code reach} cases (d'une de ses
     * cellules) ; renvoie vrai s'il a bascule. Son : octet +0x6E de l'en-tete du niveau
     * (254 dans tous les niveaux), lu par le code de l'interrupteur ($52E3A).
     */
    boolean useSwitchNear(Vector3f where, float reach) {
        Switch best = null;
        float bestD = reach * reach;
        for (Switch sw : switches) {
            for (int k : sw.cells) {
                float dx = (k % LevelMap.WIDTH) + 0.5f - where.x;
                float dz = (k / LevelMap.WIDTH) + 0.5f - where.z;
                float d = dx * dx + dz * dz;
                if (d <= bestD) {
                    bestD = d;
                    best = sw;
                }
            }
        }
        if (best == null) {
            return false;
        }
        int target = level.walls().switchTarget(best.texture);
        if (target < 0 || !level.walls().exists(target)) {
            return false;
        }
        int shift = (target - best.texture) * WallTextures.STRIPS_PER_TEXTURE;
        for (int k : best.cells) {
            stripOverride.put(k, wallStripAt(k) + shift);
        }
        best.texture = target;
        best.geometry.setMaterial(wallMaterial(target));
        switchUsed = true;
        if (sounds != null) {
            sounds.play(level.map().switchSound(), best.center);
        }
        return true;
    }

    /**
     * Attribut de la texture du premier mur plein dans la direction {@code dir}, a moins de
     * {@code reach} cases ($52B7E : la case visee), 0 s'il n'y en a pas.
     */
    int wallAttributeAhead(Vector3f from, Vector3f dir, float reach) {
        Vector3f d = new Vector3f(dir.x, 0, dir.z);
        if (d.lengthSquared() < 1e-6f) {
            return 0;
        }
        d.normalizeLocal();
        for (float t = 0; t <= reach; t += 0.05f) {
            int x = (int) Math.floor(from.x + d.x * t);
            int z = (int) Math.floor(from.z + d.z * t);
            if (x < 0 || z < 0 || x >= LevelMap.WIDTH || z >= LevelMap.HEIGHT) {
                return 0;
            }
            if (LevelMap.isSolid(level.map().wallCell(x, z))) {
                return level.walls().attribute(wallStripAt(z * LevelMap.WIDTH + x) / WallTextures.STRIPS_PER_TEXTURE);
            }
        }
        return 0;
    }

    int switchCount() {
        return switches.size();
    }

    private final List<Switch> switches = new ArrayList<>();

    private final Map<Integer, Material> wallMaterials = new HashMap<>();

    private Material wallMaterial(int texture) {
        return wallMaterials.computeIfAbsent(texture,
                t -> unshaded(Textures.opaque(level.walls().texture(t), level.palette()), false));
    }

    /**
     * Face du cote {@code d} de la cellule pleine (x, z).
     *
     * <p>Une case montre toujours SA bande (octet bas de la case) : les concepteurs posent
     * des bandes isolees ou repetees comme des carreaux (cabine d'ascenseur du niveau 02 :
     * fd fd, fb fb ; la texture 62 n'a de dessin que dans sa bande 3). Les colonnes suivent
     * les coordonnees du monde sur toutes les faces, comme un lancer de rayons : une suite
     * de bandes 84 a 87 reste continue des deux cotes d'un couloir, lue a l'endroit sur les
     * faces nord et est (« DOOR SEAL »), en miroir sur les faces sud et ouest. L'ancienne
     * inversion (1 - u) gardait le texte lisible mais affichait la bande 3 - k.
     */
    private static void addWallFace(MeshBuilder mb, int x, int z, int[] d, float u0, float u1) {
        float h = WALL_HEIGHT;
        Vector3f a;
        Vector3f b;
        float ua;
        float ub;
        // a -> b de gauche a droite vu de face : (b - a) x (haut) donne la normale sortante
        if (d[1] == -1) {          // face nord (z = z), normale -Z
            a = new Vector3f(x + 1, 0, z);
            b = new Vector3f(x, 0, z);
            ua = u0;
            ub = u1;
        } else if (d[1] == 1) {    // face sud (z = z+1), normale +Z : colonnes en miroir
            a = new Vector3f(x, 0, z + 1);
            b = new Vector3f(x + 1, 0, z + 1);
            ua = u1;
            ub = u0;
        } else if (d[0] == -1) {   // face ouest (x = x), normale -X : colonnes en miroir
            a = new Vector3f(x, 0, z);
            b = new Vector3f(x, 0, z + 1);
            ua = u1;
            ub = u0;
        } else {                   // face est (x = x+1), normale +X
            a = new Vector3f(x + 1, 0, z + 1);
            b = new Vector3f(x + 1, 0, z);
            ua = u0;
            ub = u1;
        }
        mb.quad(a, b, b.add(0, h, 0), a.add(0, h, 0), ua, 0, ub, 0, ub, 1, ua, 1);
    }

    // ---------------------------------------------------------------- sol et plafond

    /**
     * Sol = bloc de l'entree 0 de Floors, plafond = bloc de l'entree 16, animes si
     * l'en-tete du niveau donne une periode (seul le plafond du niveau 05 l'est).
     */
    /**
     * Reflet des murs dans le sol (niveau 12) : les murs retournes sous le plan du sol ; le
     * sol, dessine par-dessus, laisse voir le reflet selon la table 15 (T[mur][sol]).
     */
    private Node reflection(Node wallNode) {
        Node mirror = wallNode.clone(true);
        mirror.setName("reflet");
        mirror.setLocalScale(1, -1, 1);
        mirror.depthFirstTraversal(sp -> {
            if (sp instanceof Geometry g) {
                g.getMaterial().getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Front);
            }
        });
        return mirror;
    }

    /** Opacite du sol au-dessus du reflet : 1 - poids du reflet dans la table 15. */
    private float floorOpacity() {
        if (!level.map().reflectiveFloor() || !level.alpha().exists(15)) {
            return 1f;
        }
        return Math.max(0.2f, Math.min(1f, 1f - level.alpha().fit(15, 0x80, level.palette()).alpha() / 255f));
    }

    private Node floorAndCeiling() {
        LevelMap map = level.map();
        FloorTextures ft = level.floors();
        List<Material> floorMats = materials(ft.floorVariants());
        List<Material> ceilMats = materials(ft.ceilingVariants());
        int[] variant = map.floorVariants();
        Map<Integer, MeshBuilder> floors = new HashMap<>();
        Map<Integer, MeshBuilder> ceils = new HashMap<>();
        float s = FLOOR_CELLS_PER_TEXTURE;
        float h = WALL_HEIGHT;
        for (int z = 0; z < LevelMap.HEIGHT; z++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                int v = variant[z * LevelMap.WIDTH + x];
                if (v < 0) {
                    continue;
                }
                float u0 = x / s;
                float u1 = (x + 1) / s;
                float v0 = z / s;
                float v1 = (z + 1) / s;
                floors.computeIfAbsent(Math.min(v, floorMats.size() - 1), k -> new MeshBuilder())
                        .quad(new Vector3f(x, 0, z + 1), new Vector3f(x + 1, 0, z + 1), new Vector3f(x + 1, 0, z),
                                new Vector3f(x, 0, z), u0, v1, u1, v1, u1, v0, u0, v0);
                ceils.computeIfAbsent(Math.min(v, ceilMats.size() - 1), k -> new MeshBuilder())
                        .quad(new Vector3f(x, h, z), new Vector3f(x + 1, h, z), new Vector3f(x + 1, h, z + 1),
                                new Vector3f(x, h, z + 1), u0, v0, u1, v0, u1, v1, u0, v1);
            }
        }
        Node node = new Node("sol-plafond");
        float opacity = floorOpacity();
        if (opacity < 1f) {
            for (Material m : floorMats) {
                m.setColor("Color", new ColorRGBA(1, 1, 1, opacity));
                m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
            }
        }
        for (Map.Entry<Integer, MeshBuilder> e : floors.entrySet()) {
            Geometry g = zoneSurface("sol" + e.getKey(), e.getValue().build(), floorMats, e.getKey(),
                    map.floorAnimationPeriod());
            if (opacity < 1f) {
                g.setQueueBucket(RenderQueue.Bucket.Transparent);
            }
            node.attachChild(g);
        }
        for (Map.Entry<Integer, MeshBuilder> e : ceils.entrySet()) {
            node.attachChild(zoneSurface("plafond" + e.getKey(), e.getValue().build(), ceilMats, e.getKey(),
                    map.ceilingAnimationPeriod()));
        }
        floorZones = floors.size();
        return node;
    }

    private List<Material> materials(List<IndexedImage> images) {
        List<Material> mats = new ArrayList<>();
        for (IndexedImage img : images) {
            mats.add(unshaded(Textures.opaque(img, level.palette()), false));
        }
        return mats;
    }

    /**
     * Sol ou plafond d'une zone : texture de sa variante ; si l'en-tete donne une periode,
     * les variantes defilent comme dans le jeu (index + 1), a partir de celle de la zone.
     */
    private Geometry zoneSurface(String name, Mesh mesh, List<Material> variants, int v, int periodTicks) {
        Geometry g = new Geometry(name, mesh);
        g.setMaterial(variants.get(v));
        if (periodTicks > 0 && variants.size() > 1) {
            List<Material> cycle = new ArrayList<>();
            for (int k = 0; k < variants.size(); k++) {
                cycle.add(variants.get((v + k) % variants.size()));
            }
            g.addControl(new FrameCycler(cycle, periodTicks / TICKS_PER_SECOND));
        }
        return g;
    }

    // ---------------------------------------------------------------- sprites

    /**
     * Objet invisible mais destructible : les quatre 0x21 qui entourent la citerne 0x36 du
     * niveau 01 en sont la coque ; leur sequence de destruction (0x22-0x32) est la boule de
     * feu, declenchee par le souffle de la citerne ($555F0). Cache jusqu'a sa destruction.
     */
    private void hiddenTarget(Node node, LevelMap.Placement p, ObjectFrames.ObjectType ot) {
        if (ot.strength() <= 0 || ot.destroyFirst() <= 0 || ot.destroyLast() < ot.destroyFirst()) {
            return;
        }
        Geometry g = billboard(node, ot.destroyFirst(), p.column() + 0.5f, p.row() + 0.5f);
        if (g == null) {
            return;
        }
        g.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
        Target t = new Target();
        t.geometry = g;
        t.number = p.type();
        t.center = new Vector3f(p.column() + 0.5f, 0, p.row() + 0.5f);
        t.radius = 0.5f;
        t.hp = ot.strength();
        t.startCell = p.row() * LevelMap.WIDTH + p.column();
        t.destroyFirst = ot.destroyFirst();
        t.destroyLast = ot.destroyLast();
        t.cells.addAll(lastSolid);
        t.hidden = true;
        t.shootable = ot.shootable();
        t.blastable = ot.blastable();
        targets.add(t);
    }

    private Node sprites() {
        Node node = new Node("sprites");
        ObjectFrames of = level.objects();
        for (LevelMap.Placement p : level.map().placements()) {
            int type = p.type();
            lastSolid.clear();
            markSolid(p);
            if (p.isPanel()) {
                if (addPanel(node, p)) {
                    panels++;
                } else {
                    missingObjects++;
                }
                continue;
            }
            if (type > 0xFF || !of.exists(type)) {
                missingObjects++;
                continue;
            }
            if (!of.visible(type)) {
                invisibleObjects++;
                hiddenTarget(node, p, of.objectType(type));
                continue;
            }
            ObjectFrames.ObjectType ot = of.objectType(type);
            int first = ot.hasIdleAnimation() && !ot.triggered() ? ot.idleFirst() : type;
            Geometry g = billboard(node, first, p.column() + 0.5f, p.row() + 0.5f);
            if (g == null) {
                missingObjects++;
                continue;
            }
            animate(g, ot);
            placed.put(p.row() * LevelMap.WIDTH + p.column(), new Placed(g, ot));
            if (ot.pickup()) {
                Pickup pk = new Pickup();
                pk.geometry = g;
                pk.type = ot;
                pk.center = new Vector3f(p.column() + 0.5f, 0, p.row() + 0.5f);
                pk.startCell = p.row() * LevelMap.WIDTH + p.column();
                pickups.add(pk);
                objects++;
                continue;
            }
            // objet destructible : resistance et images de destruction de sa fiche
            if (ot.strength() > 0 && ot.destroyFirst() > 0 && ot.destroyLast() >= ot.destroyFirst()) {
                Target t = new Target();
                t.geometry = g;
                t.number = type;
                t.center = new Vector3f(p.column() + 0.5f, 0, p.row() + 0.5f);
                t.radius = spriteSizes.get(first)[0] / 2;
                t.hp = ot.strength();
                t.startCell = p.row() * LevelMap.WIDTH + p.column();
                t.destroyFirst = ot.destroyFirst();
                t.destroyLast = ot.destroyLast();
                t.cells.addAll(lastSolid);
                t.shootable = ot.shootable();
                t.blastable = ot.blastable();
                targets.add(t);
            }
            objects++;
        }
        sceneNode = node;
        for (LevelMap.Enemy e : level.map().enemies()) {
            if (addEnemy(e.type(), e.column() + 0.5f, e.row() + 0.5f, direction(e.angle()),
                    e.row() * LevelMap.WIDTH + e.column()) != null) {
                enemies++;
            }
        }
        projectileNode = new Node("projectiles");
        node.attachChild(projectileNode);
        return node;
    }

    private Node sceneNode;

    /** Objet pose sur une case (pour les animations commandees par les scripts). */
    private record Placed(Geometry geometry, ObjectFrames.ObjectType type) {
    }

    private final Map<Integer, Placed> placed = new HashMap<>();

    /**
     * Actions 11 et 10 des scripts ($51BA8, $51B78) : lancer ou arreter l'animation de
     * l'objet pose sur la case (machines, ecrans...). Faux s'il n'y a pas d'objet anime.
     */
    boolean animateObject(int cell, boolean run) {
        Placed pl = placed.get(cell);
        if (pl == null || !pl.type().hasIdleAnimation() || !(pl.geometry().getMesh() instanceof Quad)) {
            return false;
        }
        ObjectFrames.ObjectType ot = pl.type();
        pl.geometry().removeControl(SpriteAnim.class);
        if (run) {
            List<Integer> frames = new ArrayList<>();
            for (int f = ot.idleFirst(); f <= ot.idleLast(); f++) {
                frames.add(f);
            }
            float period = ot.loops() || ot.period() == 0 ? framePeriod(ot.number(), 1f / IDLE_FPS)
                    : Math.abs(ot.period()) / TICKS_PER_SECOND;
            pl.geometry().addControl(new SpriteAnim(frames, period, !ot.loops(), false));
        } else {
            setSpriteFrame(pl.geometry(), ot.number());
        }
        return true;
    }
    /** Ennemis dont le joueur a pris le corps : ils ne reviennent pas au retour dans le niveau. */
    private final java.util.Set<Integer> takenBodies = new java.util.HashSet<>();

    /**
     * Ennemi du type {@code type} (0x900 + 64 k) : resistance (+0x16), energie (+0x5A, que
     * vident la sonde et les armes paralysantes), images de mort ; null si l'image manque.
     */
    EnemyActor addEnemy(int type, float x, float z, Vector3f facing, int id) {
        Geometry g = billboard(sceneNode, type, x, z);
        if (g == null) {
            return null;
        }
        EnemyActor a = new EnemyActor();
        a.geometry = g;
        a.number = type;
        a.center = new Vector3f(x, 0, z);
        a.startCell = id;
        a.radius = spriteSizes.get(type)[0] / 2;
        ObjectFrames.EnemyType et = level.objects().enemyType(type);
        a.hp = et.strength();
        a.energy = et.word(0x5A);
        a.maxEnergy = a.energy;
        a.deathFirst = et.deathFirst();
        int dmg = et.word(0x40);
        a.damage = dmg > 0 && dmg < 200 ? dmg : 10;
        a.facing = facing;
        a.pivot = g.getParent();
        byte[] raw = et.raw();
        a.maxHp = et.strength();
        a.courage = et.word(0x38);
        a.walk = et.word(0x3A);
        a.run = et.word(0x3C);
        a.firePeriod = et.word(0x4A);
        a.spread = et.word(0x50);
        a.noise = raw[0x26] & 0xFF;
        a.turnTicks = raw[0x64] & 0xFF;
        a.hitDuration = raw[0x67] & 0xFF;
        a.heading = EnemyBrain.angle(facing.x, facing.z);
        g.addControl(new EnemyControl(a));
        targets.add(a);
        if (weapons != null) {
            applyWeapon(a);
        }
        brain.init(a);
        brain.order(a, 0);
        return a;
    }

    /** Retire un ennemi de la scene sans le tuer (son corps est pris par le joueur). */
    void removeEnemy(EnemyActor e) {
        takenBodies.add(e.startCell);
        targets.remove(e);
        e.pivot.removeFromParent();
    }

    /** La sonde bute-t-elle sur cette case (mur plein ou porte fermee) ? */
    boolean blocksProbe(int x, int z) {
        return x < 0 || z < 0 || x >= LevelMap.WIDTH || z >= LevelMap.HEIGHT
                || LevelMap.isSolid(level.map().wallCell(x, z)) || closedDoorAt(z * LevelMap.WIDTH + x);
    }

    /** Ennemi vivant le plus proche a moins de {@code r} cases du point (sonde). */
    EnemyActor enemyNear(Vector3f p, float r) {
        EnemyActor best = null;
        float bestD = r * r;
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                float d = FastMath.sqr(e.center.x - p.x) + FastMath.sqr(e.center.z - p.z);
                if (d <= bestD) {
                    bestD = d;
                    best = e;
                }
            }
        }
        return best;
    }

    /** Duree d'etourdissement quand l'energie passe sous zero (valeur choisie). */
    static final float STUN_SECONDS = 10f;

    // ---------------------------------------------------------------- combat

    /** Degats par defaut quand l'arme n'a pas de fiche lisible. */
    static final int SHOT_DAMAGE = 34;
    /*
     * Comportement des ennemis, d'apres le manuel (patrouille, alerte au bruit, attaque a
     * vue). Valeurs provisoires : les champs correspondants de la fiche ne sont pas
     * identifies.
     */
    static final float HEARING = 20f;
    static final float SIGHT = 24f;
    static final float ENEMY_SPEED = 2.5f;
    static final float ATTACK_RANGE = 12f;
    static final float ATTACK_DELAY = 1.6f;
    static final float WALK_FPS = 8f;
    /** Cadence des animations de destruction et de mort (non trouvee dans le jeu). */
    static final float DEATH_FPS = 10f;

    /** Cible : objet destructible ou ennemi. */
    static class Target {
        Geometry geometry;
        int number;
        Vector3f center;
        float radius;
        int hp;
        int destroyFirst;
        int destroyLast;
        /** Cases bloquees par la cible, liberees a sa destruction. */
        final List<Integer> cells = new ArrayList<>();
        /** Case de placement (rangee * 256 + colonne) : identifiant pour les scripts. */
        int startCell;
        /** Temps depuis la destruction, -1 tant qu'elle tient. */
        float deadT = -1;
        /** Objet invisible tant qu'il tient (coque, piece d'un decor). */
        boolean hidden;
        /** Bits 4 et 2 de +0x25 : touche par les tirs, par les souffles (ennemis : les deux). */
        boolean shootable = true;
        boolean blastable = true;

        boolean alive() {
            return deadT < 0;
        }
    }

    /** Ennemi : 64 images (8 directions x 8 poses : 0 repos, 5 touche, 7 mort). */
    static final class EnemyActor extends Target {
        Vector3f facing;
        float hitT;
        int deathFirst;
        int damage;
        fov.gs.engine.scene.Node pivot;
        boolean alerted;
        boolean moving;
        float walkT;
        float shootT;
        float cooldown = ATTACK_DELAY * (float) Math.random();
        /** Arme de l'ennemi (fiche +0x4E) : cadence et portee. */
        fov.gs.data.HandWeapons.Weapon weapon;
        float attackDelay = ATTACK_DELAY;
        float attackRange = ATTACK_RANGE;
        /** Energie (+0x5A) : sous zero, l'ennemi est etourdi et son corps peut etre pris. */
        int energy;
        int maxEnergy;
        float stunT;
        /** Bit 0 de +0x24 dans le jeu : peut se deplacer. */
        boolean canMove = true;
        /** Bit 1 de +0x24 : voit le joueur et l'attaque. */
        boolean canAttack = true;
        /** Errance par le graphe de la carte : noeud atteint, noeud vise, destination. */
        int node;
        int nextNode;
        int dest;
        float stuckT;
        /** Pose imposee par un ordre (1 : touche, 2 : tir) avant d'attaquer, en secondes. */
        float poseT;
        int poseRow;

        // ---- IA d'origine (EnemyBrain) : champs de la structure de l'acteur
        /** Etat +0x36 et bits +0x24. */
        int state;
        int bits;
        /** Cap +0x20 (0x600 par tour). */
        int heading;
        /** Cible du saut (+0x42/+0x44), cases du prochain noeud et de la destination (+0x54/+0x56). */
        float tx;
        float tz;
        int nextCell;
        int destCell;
        int next;
        /** Decompte de tir +0x4C, periode +0x4A, minuterie d'approche +0x52, de cri +0x5E. */
        int fireT;
        int firePeriod;
        int approachT;
        int shoutT;
        /** Direction memorisee +0x60 (-1 : aucune). */
        int memDir = -1;
        /** Rotation : pas +0x62, duree +0x64, compteur +0x65. */
        int turnStep;
        int turnRest;
        int turnTicks;
        int turnCount;
        /** Pose « touche » : compteur +0x66, duree +0x67. */
        int hitCount;
        int hitDuration;
        /** Courage +0x38, vitesses +0x3A / +0x3C, dispersion +0x50, rayon de bruit +0x26. */
        int courage;
        int walk;
        int run;
        int spread;
        int noise;
        int maxHp;
        /** Pose affichee (rangee 4 tir, 5 touche, 6 etourdi ; -1 : marche ou repos) et pas de marche. */
        int pose = -1;
        int walkStep;

        /** Position au tick precedent : l'affichage interpole entre deux ticks (50 Hz). */
        float prevX;
        float prevZ;

        /** Etourdi (etat 2) : son corps peut etre pris par la sonde. */
        boolean stunned() {
            return state == 2;
        }
    }

    /**
     * Ordre d'un script a un ennemi (table $60E50, posee sur l'etat +0x36 et les bits de
     * +0x24) : 0 et 12 normal (a son poste jusqu'a voir le joueur), 3 et 11 inactif, 10 se
     * deplace sans attaquer, 9 tient sa position et tire a vue (etat 9, $57D20 : bit 0
     * efface, bit 5 qui le garde dans cet etat), 4 et 5 attaque tout de suite, 1 et 2 pose
     * (touche, tir) puis attaque, 6 et 7 patrouille (ici : normal), 8 arrive (sans effet).
     */
    void command(EnemyActor e, int order) {
        brain.order(e, order);
    }

    /**
     * Arme de chaque ennemi d'apres sa fiche (+0x4E) : degats (+0x00 de la fiche d'arme),
     * cadence (+0x02) et portee (vitesse x duree du projectile), comme le tir du jeu ($58838).
     */
    void applyWeapons(fov.gs.data.HandWeapons hands) {
        this.weapons = hands;
        for (Target t : targets) {
            if (t instanceof EnemyActor e) {
                applyWeapon(e);
            }
        }
    }

    private fov.gs.data.HandWeapons weapons;

    private void applyWeapon(EnemyActor e) {
        int item;
        try {
            item = level.objects().enemyType(e.number).word(0x4E);
        } catch (RuntimeException ex) {
            return;
        }
        fov.gs.data.HandWeapons.Weapon w = weapons.weapon(item);
        if (w == null) {
            return;
        }
        e.damage = w.damage();
        e.weapon = w;
        e.attackDelay = Math.max(0.3f, w.delaySeconds());
        e.attackRange = Math.max(1.5f, Math.min(SIGHT, w.range()));
    }

    /** Dernier ordre de script de chaque ennemi, redonne au retour dans le niveau ($55550, $5EDE0). */
    private final Map<Integer, Integer> orders = new HashMap<>();

    /** Ordre a l'ennemi dont la case de depart est {@code id} ; faux s'il n'existe pas. */
    boolean commandEnemy(int id, int order) {
        Target t = targetAt(id);
        if (t instanceof EnemyActor e && e.alive()) {
            orders.put(id, order);
            command(e, order);
            return true;
        }
        return false;
    }

    /** Ordre a tous les ennemis vivants du corps {@code body} (1 = ennemi 0x900). */
    int commandBody(int body, int order) {
        int n = 0;
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive() && (e.number - 0x900) / 0x40 + 1 == body) {
                orders.put(e.startCell, order);
                command(e, order);
                n++;
            }
        }
        return n;
    }

    /** Objet a ramasser (classe 02, 04 ou 08 de sa fiche). */
    static final class Pickup {
        Geometry geometry;
        ObjectFrames.ObjectType type;
        Vector3f center;
        boolean taken;
        /** Pose par le joueur : on ne le reprend pas tant qu'il n'a pas quitte la case. */
        boolean dropped;
        /** Pose par le joueur (echange) : garde dans l'etat du niveau. */
        boolean placedByPlayer;
        int startCell;
    }

    /** Decide si le joueur prend l'objet (inventaire plein...). */
    interface PickupHandler {
        boolean take(ObjectFrames.ObjectType type);
    }

    private final List<Pickup> pickups = new ArrayList<>();
    private PickupHandler pickupHandler;
    /** Distance a laquelle on ramasse un objet en marchant dessus. */
    static final float PICKUP_RADIUS = 0.8f;

    void setPickupHandler(PickupHandler h) {
        this.pickupHandler = h;
    }

    /** Objet d'inventaire encore au sol sous le joueur ($56898), null sinon. */
    Pickup itemUnder(Vector3f where) {
        for (Pickup pk : pickups) {
            if (!pk.taken && pk.type.itemClass() == ObjectFrames.ObjectType.ITEM
                    && pk.center.distanceSquared(new Vector3f(where.x, 0, where.z)) <= PICKUP_RADIUS * PICKUP_RADIUS) {
                return pk;
            }
        }
        return null;
    }

    /** Prend l'objet sans passer par le gestionnaire (echange F2 / F3). */
    void takeItem(Pickup pk) {
        pk.taken = true;
        if (sounds != null) {
            sounds.play(level.objects().sound(ObjectFrames.SoundEvent.PICKUP, pk.type.number()), pk.center);
        }
        pk.geometry.removeControl(SpriteAnim.class);
        pk.geometry.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
    }

    /**
     * Pose au sol l'objet d'inventaire {@code type} (echange : l'ancien objet prend la place
     * du nouveau). Il ne sera pas la si l'on revient dans le niveau.
     */
    void dropItem(int type, Vector3f where) {
        if (sceneNode == null || !level.objects().exists(type)) {
            return;
        }
        Geometry g = billboard(sceneNode, type, where.x, where.z);
        if (g == null) {
            return;
        }
        Pickup pk = new Pickup();
        pk.geometry = g;
        pk.type = level.objects().objectType(type);
        pk.center = new Vector3f(where.x, 0, where.z);
        pk.startCell = -1;
        pk.taken = false;
        pk.dropped = true;
        pk.placedByPlayer = true;
        pickups.add(pk);
    }

    /**
     * Ramassage : un objet a moins de {@link #PICKUP_RADIUS} du joueur est pris si le
     * gestionnaire l'accepte. Son : table 1 pour les objets d'inventaire (251 pour la
     * plupart des armes), table 5 pour les gemmes et les soins, qui jouent aussi leur
     * animation de destruction (l'eclat).
     */
    private void checkPickups() {
        if (pickupHandler == null) {
            return;
        }
        for (Pickup pk : new ArrayList<>(pickups)) {
            // le jeu passe la case du joueur et ses 8 voisines ($5390E) : objet a une case au plus
            boolean near = Math.abs(Math.floor(pk.center.x) - Math.floor(player.x)) <= 1
                    && Math.abs(Math.floor(pk.center.z) - Math.floor(player.z)) <= 1;
            if (pk.dropped) {
                pk.dropped = near;                         // repris seulement apres etre sorti
                continue;
            }
            if (pk.taken || !near || !pickupHandler.take(pk.type)) {
                continue;
            }
            pk.taken = true;
            ObjectFrames.ObjectType ot = pk.type;
            boolean item = ot.itemClass() == ObjectFrames.ObjectType.ITEM;
            if (sounds != null) {
                // tout ramassage joue l'evenement d0=2 de l'objet ($53AA8 : gemmes et soins aussi)
                sounds.play(level.objects().sound(ObjectFrames.SoundEvent.PICKUP, ot.number()), pk.center);
            }
            // le jeu retire l'objet de la carte aussitot ($53AB0 : $55448 puis $532D0), sans animation
            pk.geometry.removeControl(SpriteAnim.class);
            pk.geometry.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
        }
    }

    /** Recoit les degats infliges au joueur. */
    interface PlayerHit {
        void hit(int damage, String by);
    }

    private PlayerHit playerHit;
    private final Vector3f player = new Vector3f();

    void setPlayerHit(PlayerHit h) {
        this.playerHit = h;
    }

    /** Ligne de vue entre deux points : ni mur ni porte fermee sur le segment. */
    boolean lineOfSight(Vector3f a, Vector3f b) {
        float dx = b.x - a.x;
        float dz = b.z - a.z;
        float len = FastMath.sqrt(dx * dx + dz * dz);
        for (float s = 0.25f; s < len; s += 0.25f) {
            int cx = (int) Math.floor(a.x + dx * s / len);
            int cz = (int) Math.floor(a.z + dz * s / len);
            if (cx < 0 || cz < 0 || cx >= LevelMap.WIDTH || cz >= LevelMap.HEIGHT
                    || LevelMap.isSolid(level.map().wallCell(cx, cz)) || closedDoorAt(cz * LevelMap.WIDTH + cx)) {
                return false;
            }
        }
        return true;
    }

    /** Essais : alerte tous les ennemis. */
    void alertAll() {
        for (Target t : targets) {
            if (t instanceof EnemyActor e) {
                e.alerted = true;
            }
        }
    }

    /** Essais : ennemis vivants et distance moyenne parcourue depuis leur case de depart. */
    String movedReport() {
        int n = 0;
        int moved = 0;
        float sum = 0;
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                float d = FastMath.sqrt(FastMath.sqr(e.center.x - (e.startCell % LevelMap.WIDTH + 0.5f))
                        + FastMath.sqr(e.center.z - (e.startCell / LevelMap.WIDTH + 0.5f)));
                sum += d;
                n++;
                moved += d > 1f ? 1 : 0;
            }
        }
        return String.format(java.util.Locale.ROOT, "%d ennemis, %d ont bouge de plus d'une case, %.1f cases en moyenne",
                n, moved, n == 0 ? 0f : sum / n);
    }

    /** Essais : distance du joueur a l'ennemi vivant le plus proche, et a-t-il la vue ? */
    String nearestEnemy() {
        float best = Float.MAX_VALUE;
        EnemyActor be = null;
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                float d = e.center.distance(player);
                if (d < best) {
                    best = d;
                    be = e;
                }
            }
        }
        if (be == null) {
            return "aucun ennemi vivant";
        }
        return String.format(java.util.Locale.ROOT, "ennemi %x a %.1f cases (%.1f, %.1f)%s", be.number, best,
                be.center.x, be.center.z, lineOfSight(be.center, player) ? ", en vue" : "");
    }

    /** Un ennemi vivant occupe-t-il le point (x, z) a moins d'une case ? */
    boolean enemyAt(float x, float z) {
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                float dx = e.center.x - x;
                float dz = e.center.z - z;
                if (dx * dx + dz * dz < 0.9f) {
                    return true;
                }
            }
        }
        return false;
    }

    private final List<Target> targets = new ArrayList<>();

    /** Resultat d'un tir, pour le journal et les essais. */
    record Shot(String what, float distance, boolean killed) {
    }

    /**
     * Tir instantane depuis {@code origin} dans la direction horizontale de {@code dir} :
     * s'arrete au premier mur ou porte fermee ; touche la cible la plus proche dont le
     * sprite croise la ligne de tir. Sons : impact et destruction lus dans les tables
     * d'evenements de la cible (Objects, entrees 0xDA2 et 0xDA5).
     */
    Shot shoot(Vector3f origin, Vector3f dir) {
        return shoot(origin, dir, SHOT_DAMAGE, 64f);
    }

    /** Tir du joueur : la premiere cible sur la ligne, a moins de {@code range} cases. */
    /** Distance de ce que vise le joueur (mur, porte fermee, cible touchable), sans degats. */
    float aimDistance(Vector3f origin, Vector3f dir) {
        Vector3f d = new Vector3f(dir.x, 0, dir.z);
        if (d.lengthSquared() < 1e-6f) {
            return 0;
        }
        d.normalizeLocal();
        float wall = 0;
        while (wall < 64f) {
            int cx = (int) Math.floor(origin.x + d.x * wall);
            int cz = (int) Math.floor(origin.z + d.z * wall);
            if (cx < 0 || cz < 0 || cx >= LevelMap.WIDTH || cz >= LevelMap.HEIGHT
                    || LevelMap.isSolid(level.map().wallCell(cx, cz)) || closedDoorAt(cz * LevelMap.WIDTH + cx)) {
                break;
            }
            wall += 0.05f;
        }
        float best = wall;
        for (Target t : targets) {
            if (!t.alive() || !t.shootable) {
                continue;
            }
            float vx = t.center.x - origin.x;
            float vz = t.center.z - origin.z;
            float along = vx * d.x + vz * d.z;
            if (along > 0 && along < best && Math.abs(vx * d.z - vz * d.x) <= Math.max(0.35f, t.radius * 0.8f)) {
                best = along;
            }
        }
        return best;
    }

    Shot shoot(Vector3f origin, Vector3f dir, int damage, float range) {
        // le tir du joueur n'est pas une source de bruit dans le jeu ($58D18 : morts, objets detruits, coups)
        Vector3f d = new Vector3f(dir.x, 0, dir.z);
        if (d.lengthSquared() < 1e-6f) {
            return new Shot("rien", 0, false);
        }
        d.normalizeLocal();
        float wall = 0;
        while (wall < Math.min(64f, range)) {
            float x = origin.x + d.x * wall;
            float z = origin.z + d.z * wall;
            int cx = (int) Math.floor(x);
            int cz = (int) Math.floor(z);
            if (cx < 0 || cz < 0 || cx >= LevelMap.WIDTH || cz >= LevelMap.HEIGHT
                    || LevelMap.isSolid(level.map().wallCell(cx, cz)) || closedDoorAt(cz * LevelMap.WIDTH + cx)) {
                break;
            }
            wall += 0.05f;
        }
        Target best = null;
        float bestT = wall;
        for (Target t : targets) {
            if (!t.alive() || !t.shootable) {
                continue;
            }
            float vx = t.center.x - origin.x;
            float vz = t.center.z - origin.z;
            float along = vx * d.x + vz * d.z;
            if (along <= 0 || along >= bestT) {
                continue;
            }
            float perp = Math.abs(vx * d.z - vz * d.x);
            if (perp <= Math.max(0.35f, t.radius * 0.8f)) {
                best = t;
                bestT = along;
            }
        }
        if (best == null) {
            return new Shot("mur", wall, false);
        }
        ObjectFrames of = level.objects();
        best.hp -= damage;
        boolean killed = best.hp <= 0;
        if (sounds != null) {
            sounds.play(of.sound(ObjectFrames.SoundEvent.HIT, best.number), best.center);
        }
        if (best instanceof EnemyActor e) {
            e.hitT = 0.25f;
        }
        if (killed) {
            destroy(best);
        }
        return new Shot((best instanceof EnemyActor ? "ennemi " : "objet ") + Integer.toHexString(best.number),
                bestT, killed);
    }

    /** Degats sur une cible (son d'impact, pose « touche ») ; vrai si elle est detruite. */
    private boolean damage(Target t, int amount) {
        return damage(t, amount, 0);
    }

    /**
     * Degats de resistance et d'energie (+0x00 et +0x18 de la fiche d'arme, $579D8) : un
     * ennemi dont l'energie passe sous zero est etourdi ($57A06 : etat 2).
     */
    boolean damage(Target t, int amount, int energyAmount) {
        if (!t.alive()) {
            return false;
        }
        if (t instanceof EnemyActor e) {
            brain.hit(e, amount, Math.max(0, energyAmount));      // $579D0
            if (e.stunned()) {
                System.out.println("Ennemi " + Integer.toHexString(e.number) + " etourdi");
            }
        } else {
            t.hp -= amount;
            if (sounds != null) {
                sounds.play(level.objects().sound(ObjectFrames.SoundEvent.HIT, t.number), t.center);
            }
        }
        if (t.hp <= 0) {
            destroy(t);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- projectiles

    /** Equipe du joueur (+0x27 = 0xFF) : ses tirs ne le touchent pas. */
    private static final int PLAYER_TEAM = 0xFF;
    /** Depart du tir du joueur : 90 unites devant lui (table de rayon 90, pointeur $54010). */
    private static final float MUZZLE = 90f / LevelMap.CELL_UNITS;
    /** Case voisine par octant de cap (table $57600) : 0 = +X, 2 = +Z. */
    private static final int[][] OCTANT = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};
    /** Places de trainee par projectile ($5775C : index sur 5 bits). */
    private static final int TRAIL_SLOTS = 32;

    /**
     * Projectile en vol (structure de 0x2E octets du jeu), puis son explosion (images
     * d'impact) jusqu'a disparition. Position en cases ; y = hauteur du tir.
     */
    private static final class Projectile {
        Node pivot;
        Geometry geometry;
        Vector3f pos;
        Vector3f dir;
        int octant;
        /** Vitesse (+0x0E de l'arme) et duree restante en sous-pas (+0x10, de +0x12). */
        int speed;
        int life;
        /** Trainee tant que la duree est sous +0x14 ; periode de ses images (+0x11). */
        int trailLimit;
        float trailPeriod;
        int trails;
        /** +0x16 de l'arme : s'eteint au bout de sa course au lieu d'exploser. */
        boolean fizzles;
        int damage;
        int energyDamage;
        int radius;
        int areaDamage;
        int areaEnergy;
        /** Rayon du bruit de l'impact (+0x26, de +0x1F de l'arme ; 0 pour les ennemis). */
        int noise;
        /** Equipe du tireur (+0x27) : 0xFF le joueur, type de corps pour un ennemi. */
        int team;
        String by;
        int cell;
        /** Image de vol (+0x08), compteur et periode (+0x2D / +0x2C). */
        int frame;
        int frameCount;
        int framePeriod;
        int impactFirst;
        int impactLast;
        int trailFirst;
        int trailLast;
        boolean started;
        boolean gone;
        List<Integer> impact;
        float period;
        float impactT = -1;
        int template;
    }

    /** Image de trainee : joue une fois les images +0x1C a +0x1E puis disparait. */
    private record Trail(Node pivot, float duration, Projectile owner, float[] t) {
    }

    private final List<Projectile> projectiles = new ArrayList<>();
    private final List<Trail> trails = new ArrayList<>();
    private Node projectileNode;
    private float projectileClock;

    /** Tir du joueur (voir {@link #launch(Vector3f, Vector3f, fov.gs.data.HandWeapons.Weapon, EnemyActor, String)}). */
    boolean launch(Vector3f from, Vector3f dir, fov.gs.data.HandWeapons.Weapon w, boolean fromPlayer, String by) {
        return launch(from, dir, w, null, by);
    }

    /**
     * Lance le projectile de l'arme {@code w} ($53B96 pour le joueur, $58838 pour un
     * ennemi) : fiche Explode 0x100 + 64 n (image de vol +0x08, impact +0x18/+0x1A, trainee
     * +0x1C/+0x1E ou l'impact, souffle +0x28). Le tir du joueur part a 90 unites devant lui,
     * tourne de l'angle +0x0A de l'arme ; celui d'un ennemi part de sa case. Faux si l'arme
     * n'a pas de projectile.
     */
    boolean launch(Vector3f from, Vector3f dir, fov.gs.data.HandWeapons.Weapon w, EnemyActor shooter, String by) {
        int template = fov.gs.data.Level.EXPLODE_FIRST + w.item() * 64;
        ObjectFrames of = level.spritesFor(template);
        byte[] d;
        try {
            d = of == null ? null : of.descriptor(level.spriteIndex(template));
        } catch (RuntimeException e) {
            d = null;
        }
        Vector3f flat = new Vector3f(dir.x, 0, dir.z);
        if (d == null || projectileNode == null || flat.lengthSquared() < 1e-6f) {
            return false;
        }
        flat.normalizeLocal();
        int first = u16(d, 0x08);
        Geometry g = billboard(projectileNode, first, from.x, from.z);
        if (g == null) {
            return false;
        }
        Projectile p = new Projectile();
        p.geometry = g;
        p.pivot = g.getParent();
        p.pivot.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);   // montre au premier tick
        p.dir = flat;
        p.octant = Math.floorMod(Math.round(FastMath.atan2(flat.z, flat.x) / FastMath.QUARTER_PI), 8);
        p.pos = from.clone();
        if (shooter == null) {
            float phi = w.angle() * FastMath.TWO_PI / LevelMap.FULL_TURN;
            Vector3f right = new Vector3f(-flat.z, 0, flat.x);
            p.pos.addLocal(flat.mult(FastMath.cos(phi) * MUZZLE)).addLocal(right.multLocal(FastMath.sin(phi) * MUZZLE));
            p.team = PLAYER_TEAM;
            p.noise = w.noise();
        } else {
            p.team = (shooter.number - 0x900) >> 6 & 0xFF;
        }
        // un pas en arriere : le premier sous-pas le ramene au point de depart ($53CCA)
        float back = Math.min(w.speed(), 128) * fov.gs.data.HandWeapons.Weapon.CELLS_PER_SPEED;
        p.pos.subtractLocal(flat.x * back, 0, flat.z * back);
        p.cell = cellKey(p.pos);
        p.speed = w.speed();
        p.life = w.lifetime();
        p.trailLimit = w.trailLimit();
        p.trailPeriod = Math.max(1, w.trailPeriod()) / TICKS_PER_SECOND;
        p.fizzles = w.fizzles();
        p.damage = w.damage();
        p.energyDamage = w.energyDamage();
        p.radius = d[0x28] & 0xFF;
        p.areaDamage = d[0x29] & 0xFF;
        p.areaEnergy = d[0x2A] & 0xFF;
        p.by = by;
        p.frame = first;
        p.framePeriod = (d[0x2C] & 0xFF) == 0 ? 256 : d[0x2C] & 0xFF;
        p.period = Math.max(1, d[0x2C] & 0xFF) / TICKS_PER_SECOND;
        p.impactFirst = u16(d, 0x18);
        p.impactLast = u16(d, 0x1A);
        p.trailFirst = u16(d, 0x1C) != 0 ? u16(d, 0x1C) : p.impactFirst;
        p.trailLast = u16(d, 0x1C) != 0 ? u16(d, 0x1E) : p.impactLast;
        p.template = template;
        p.pivot.setLocalTranslation(p.pos.x, p.pos.y - BOX_UNITS / 2f, p.pos.z);
        projectiles.add(p);
        if (sounds != null) {
            sounds.play(of.sound(ObjectFrames.LAUNCH, level.spriteIndex(template)), from);
        }
        return true;
    }

    private static final float BOX_UNITS = ObjectFrames.BOX / TEXELS_PER_UNIT;

    private static int u16(byte[] d, int o) {
        return (d[o] & 0xFF) << 8 | d[o + 1] & 0xFF;
    }

    private static int cellKey(Vector3f p) {
        return (int) Math.floor(p.z) * LevelMap.WIDTH + (int) Math.floor(p.x);
    }

    /** Vol a 50 ticks par seconde ($575C4), puis images d'impact et trainees. */
    private void updateProjectiles(float tpf) {
        projectiles.addAll(pendingProjectiles);
        pendingProjectiles.clear();
        projectileClock = Math.min(projectileClock + tpf, 0.1f);
        while (projectileClock >= 1f / TICKS_PER_SECOND) {
            projectileClock -= 1f / TICKS_PER_SECOND;
            Map<Integer, List<Target>> byCell = null;
            for (Projectile p : new ArrayList<>(projectiles)) {
                if (p.impactT < 0 && !p.gone) {
                    if (byCell == null) {
                        byCell = targetsByCell();
                    }
                    tick(p, byCell);
                }
            }
        }
        for (java.util.Iterator<Projectile> it = projectiles.iterator(); it.hasNext();) {
            Projectile p = it.next();
            if (p.gone) {
                p.pivot.removeFromParent();
                it.remove();
            } else if (p.impactT >= 0) {
                p.impactT += tpf;
                if (p.impactT >= p.impact.size() * p.period) {
                    p.pivot.removeFromParent();
                    it.remove();
                }
            } else if (p.started) {
                p.pivot.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
                p.pivot.setLocalTranslation(p.pos.x, p.pos.y - BOX_UNITS / 2f, p.pos.z);
            }
        }
        for (java.util.Iterator<Trail> it = trails.iterator(); it.hasNext();) {
            Trail t = it.next();
            t.t()[0] += tpf;
            if (t.t()[0] >= t.duration()) {
                t.pivot().removeFromParent();
                t.owner().trails--;
                it.remove();
            }
        }
    }

    /** Cibles touchables par case (listes d'objets par case du jeu, $85768). */
    private Map<Integer, List<Target>> targetsByCell() {
        Map<Integer, List<Target>> m = new HashMap<>();
        for (Target t : targets) {
            if (t.alive() && t.shootable) {
                m.computeIfAbsent(cellKey(t.center), k -> new ArrayList<>()).add(t);
            }
        }
        return m;
    }

    /**
     * Un tick de vol ($57618) : la vitesse est parcourue par sous-pas de 128 au plus
     * (1 case) ; a chaque sous-pas la duree baisse d'un cran, la case atteinte et les trois
     * cases devant (selon l'octant du cap) sont examinees, puis une trainee est posee si la
     * case change. Les images de vol avancent toutes les +0x2C ticks.
     */
    private void tick(Projectile p, Map<Integer, List<Target>> byCell) {
        p.started = true;
        int d7 = p.speed;
        do {
            float step = Math.min(d7, 128) * fov.gs.data.HandWeapons.Weapon.CELLS_PER_SPEED;
            float nx = p.pos.x + p.dir.x * step;
            float nz = p.pos.z + p.dir.z * step;
            int cx = (int) Math.floor(nx);
            int cz = (int) Math.floor(nz);
            if (--p.life < 0) {
                if (p.fizzles) {
                    p.gone = true;                       // +0x16 : s'eteint ($57864)
                } else {
                    explode(p);                          // $57810
                }
                return;
            }
            if (cx < 0 || cz < 0 || cx >= LevelMap.WIDTH || cz >= LevelMap.HEIGHT
                    || LevelMap.isSolid(level.map().wallCell(cx, cz)) || closedDoorAt(cz * LevelMap.WIDTH + cx)) {
                explode(p);                              // mur ou porte : bit 6 de la case
                return;
            }
            boolean hit = hitCell(p, cx, cz, true, byCell);
            for (int k = -1; k <= 1; k++) {
                int[] o = OCTANT[(p.octant + k) & 7];
                hit |= hitCell(p, cx + o[0], cz + o[1], false, byCell);
            }
            if (hit) {
                explode(p);
                return;
            }
            int cell = cz * LevelMap.WIDTH + cx;
            if (p.trailLimit > p.life && cell != p.cell) {
                spawnTrail(p);                           // a l'ancienne position ($57700)
            }
            p.pos.x = nx;
            p.pos.z = nz;
            p.cell = cell;
            d7 -= 128;
        } while (d7 > 0);
        if (++p.frameCount >= p.framePeriod) {
            p.frameCount = 0;
            p.frame = nextFlightFrame(p.frame);
            setSpriteFrame(p.geometry, p.frame);
        }
    }

    /**
     * Image de vol suivante ($57794) : +1, retour au debut du groupe de 32 si l'image
     * manque, bit 5 efface (les images 0x20-0x3F du bloc sont l'impact et la trainee).
     */
    private int nextFlightFrame(int f) {
        int hi = f & ~0xFF;
        int lo = f + 1 & 0xFF;
        if (spriteMaterial(hi | lo) == null) {
            lo &= 0xE0;
        }
        return hi | lo & 0xDF;
    }

    /**
     * Cibles touchees dans une case ($577B8) : toute cible touchable (+0x25 bit 4) d'une
     * autre equipe (+0x27) ; dans une case voisine, pas celles dont le bit 0 de +0x25 est
     * mis (touchees seulement dans leur propre case). Toutes celles de la case sont touchees.
     */
    private boolean hitCell(Projectile p, int x, int z, boolean own, Map<Integer, List<Target>> byCell) {
        boolean hit = false;
        if (p.team != PLAYER_TEAM && (int) Math.floor(player.x) == x && (int) Math.floor(player.z) == z) {
            if (playerHit != null) {
                playerHit.hit(p.damage, p.by);
            }
            hit = true;
        }
        List<Target> here = byCell.get(z * LevelMap.WIDTH + x);
        if (here == null) {
            return hit;
        }
        for (Target t : here) {
            if (!t.alive() || teamOf(t) == p.team || !own && (descriptorByte(t.number, 0x25) & 1) != 0) {
                continue;
            }
            damage(t, p.damage, p.energyDamage);
            hit = true;
        }
        return hit;
    }

    /** Equipe (+0x27) : type de corps pour un ennemi ($5EB76), octet de la fiche sinon. */
    private int teamOf(Target t) {
        return t instanceof EnemyActor ? (t.number - 0x900) >> 6 & 0xFF : descriptorByte(t.number, 0x27);
    }

    /** Image de trainee laissee a la position du projectile (images +0x1C a +0x1E). */
    private void spawnTrail(Projectile p) {
        if (p.trails >= TRAIL_SLOTS || p.trailFirst == 0 || p.trailLast < p.trailFirst) {
            return;
        }
        Geometry g = billboard(projectileNode, p.trailFirst, p.pos.x, p.pos.z);
        if (g == null) {
            return;
        }
        List<Integer> frames = new ArrayList<>();
        for (int f = p.trailFirst; f <= p.trailLast && frames.size() < 64; f++) {
            frames.add(f);
        }
        g.addControl(new SpriteAnim(frames, p.trailPeriod, true, false));
        Node pivot = g.getParent();
        pivot.setLocalTranslation(p.pos.x, p.pos.y - BOX_UNITS / 2f, p.pos.z);
        trails.add(new Trail(pivot, frames.size() * p.trailPeriod, p, new float[1]));
        p.trails++;
    }

    /**
     * Fin de vol ($57810) : son d'impact, images +0x18 a +0x1A, souffle si le projectile a
     * un rayon (+0x28, formule de {@link #applyBlast}) et bruit (+0x26) pour les ennemis.
     */
    private void explode(Projectile p) {
        p.started = true;
        if (sounds != null) {
            ObjectFrames of = level.spritesFor(p.template);
            int k = level.spriteIndex(p.template);
            sounds.play(of.sound(ObjectFrames.SoundEvent.HIT, k), p.pos);
        }
        p.pivot.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
        p.pivot.setLocalTranslation(p.pos.x, p.pos.y - BOX_UNITS / 2f, p.pos.z);
        if (p.radius > 0) {
            queueBlast(p.pos, p.radius, p.areaDamage, p.areaEnergy, p.by);
        }
        if (p.noise > 0) {
            brain.noise(p.pos, p.noise);                         // $58D18
        }
        p.impact = new ArrayList<>();
        for (int f = p.impactFirst; f > 0 && f <= p.impactLast && p.impact.size() < 64; f++) {
            p.impact.add(f);
        }
        if (p.impact.isEmpty()) {
            p.impact.add(-1);                                    // aucune image : disparait au tour suivant
        }
        p.geometry.removeControl(SpriteAnim.class);
        p.geometry.addControl(new SpriteAnim(p.impact, p.period, true, false));
        p.impactT = 0;
    }

    /**
     * Etat d'un niveau a garder quand on le quitte (le jeu tient des listes semblables par
     * niveau en $67E88 : portes verrouillees, objets detruits, objets lâches...).
     */
    record State(java.util.Set<Integer> locked, java.util.Set<Integer> unlocked, java.util.Set<Integer> destroyed,
            java.util.Set<Integer> taken, Map<Integer, Integer> strips, Map<Integer, Integer> touch,
            List<float[]> dropped, Map<Integer, Integer> orders) {
    }

    State snapshot() {
        java.util.Set<Integer> locked = new java.util.HashSet<>();
        java.util.Set<Integer> unlocked = new java.util.HashSet<>();
        for (Door d : doors) {
            int key = d.cells.iterator().next();
            (d.locked ? locked : unlocked).add(key);
        }
        java.util.Set<Integer> destroyed = new java.util.HashSet<>();
        for (Target t : targets) {
            if (!t.alive()) {
                destroyed.add(t.startCell);
            }
        }
        destroyed.addAll(takenBodies);
        java.util.Set<Integer> taken = new java.util.HashSet<>();
        for (Pickup pk : pickups) {
            if (pk.taken) {
                taken.add(pk.startCell);
            }
        }
        List<float[]> dropped = new ArrayList<>();
        for (Pickup pk : pickups) {
            if (pk.placedByPlayer && !pk.taken) {
                dropped.add(new float[]{pk.type.number(), pk.center.x, pk.center.z});
            }
        }
        return new State(locked, unlocked, destroyed, taken, new HashMap<>(stripOverride), new HashMap<>(touchOverride),
                dropped, new HashMap<>(orders));
    }

    /** Remet un niveau dans l'etat ou on l'a laisse (sans sons ni animations). */
    void restore(State s) {
        for (Door d : doors) {
            int key = d.cells.iterator().next();
            if (s.locked().contains(key)) {
                d.locked = true;
            } else if (s.unlocked().contains(key)) {
                d.locked = false;
            }
        }
        for (Target t : targets) {
            if (s.destroyed().contains(t.startCell) && t.alive()) {
                t.deadT = 10f;
                t.hp = 0;
                for (int k : t.cells) {
                    removeSolid(k);
                }
                if (t instanceof EnemyActor) {
                    t.geometry.getParent().setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
                } else {
                    t.geometry.removeControl(SpriteAnim.class);
                    t.geometry.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
                    setSpriteFrame(t.geometry, finalFrame(t));
                }
            }
        }
        for (Pickup pk : pickups) {
            if (s.taken().contains(pk.startCell)) {
                pk.taken = true;
                pk.geometry.removeControl(SpriteAnim.class);
                pk.geometry.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
            }
        }
        for (Map.Entry<Integer, Integer> e : s.strips().entrySet()) {
            setWallStrip(e.getKey(), e.getValue());
        }
        if (s.touch() != null) {
            for (Map.Entry<Integer, Integer> e : s.touch().entrySet()) {
                setTouchEffect(e.getKey(), e.getValue());
            }
        }
        if (s.orders() != null) {
            for (Map.Entry<Integer, Integer> e : s.orders().entrySet()) {
                commandEnemy(e.getKey(), e.getValue());
            }
        }
        if (s.dropped() != null) {
            for (float[] d : s.dropped()) {
                dropItem((int) d[0], new Vector3f(d[1], 0, d[2]));
                pickups.get(pickups.size() - 1).dropped = false;
            }
        }
    }

    // ---------------------------------------------------------------- contact

    /**
     * Effet au contact des objets (+0x14 de la fiche, signe ; -80 pour les barrieres
     * invisibles 4 du niveau 02) : ajoute a la sante du joueur ($53956, qui retire la
     * valeur des degats subis) quand il est sur une case de declencheurs (bit 7) a cote de
     * l'objet. Le jeu passe la case du joueur et ses voisines ($56FA0) au plus une fois par
     * tick, dans le code du deplacement.
     */
    private final Map<Integer, Integer> touchEffect = new HashMap<>();
    private final Map<Integer, Integer> touchOverride = new HashMap<>();

    private void initTouchEffects() {
        touchEffect.clear();
        for (LevelMap.Placement p : level.map().placements()) {
            int t = p.type();
            if (t > 0xFF && (t >> 8) != 0x0D) {
                continue;
            }
            byte[] d = level.objects().descriptor(t);
            if (d != null) {
                int v = (short) ((d[0x14] & 0xFF) << 8 | d[0x15] & 0xFF);
                if (v != 0) {
                    touchEffect.put(p.row() * LevelMap.WIDTH + p.column(), v);
                }
            }
        }
    }

    /** Action 8 des scripts : nouvel effet de l'objet de la case (0 : barriere coupee). */
    void setTouchEffect(int cell, int value) {
        touchOverride.put(cell, value);
        if (value == 0) {
            touchEffect.remove(cell);
        } else {
            touchEffect.put(cell, value);
        }
    }

    /** Somme des effets au contact autour du joueur, 0 hors des cases de declencheurs. */
    int touchEffectAt(Vector3f where) {
        if (touchEffect.isEmpty()) {
            return 0;
        }
        int x = (int) Math.floor(where.x);
        int z = (int) Math.floor(where.z);
        if (x < 0 || z < 0 || x >= LevelMap.WIDTH || z >= LevelMap.HEIGHT
                || (level.map().wallCell(x, z) & 0x80) == 0) {
            return 0;
        }
        int sum = 0;
        int[][] around = {{0, 0}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}};
        for (int[] o : around) {
            Integer v = touchEffect.get((z + o[1]) * LevelMap.WIDTH + x + o[0]);
            if (v != null) {
                sum += v;
            }
        }
        return sum;
    }

    /** Detruit la cible : cases liberees, son de destruction, images de destruction. */
    private void destroy(Target t) {
        System.out.printf(java.util.Locale.ROOT, "Detruit : %s %x en (%d,%d)%n", t instanceof EnemyActor ? "ennemi" : "objet",
                t.number, (int) Math.floor(t.center.x), (int) Math.floor(t.center.z));
        t.deadT = 0;
        t.hp = Math.min(t.hp, 0);
        for (int k : t.cells) {
            removeSolid(k);
        }
        if (sounds != null) {
            sounds.play(level.objects().sound(ObjectFrames.SoundEvent.DESTROY, t.number), t.center);
        }
        int noiseRadius = t instanceof EnemyActor e ? e.noise : descriptorByte(t.number, 0x26);
        if (noiseRadius > 0) {
            brain.noise(t.center, noiseRadius);                     // $58D18
        }
        if (!(t instanceof EnemyActor)) {
            List<Integer> frames = new ArrayList<>();
            for (int f = t.destroyFirst; f <= t.destroyLast; f++) {
                frames.add(f);
            }
            // fin de sequence ($55178) : l'objet reste sur la derniere image ; sans le bit 5
            // de +0x23, il est retire de la carte ($553D0)
            if (finalFrame(t) < 0) {
                frames.add(-1);
            }
            t.geometry.removeControl(SpriteAnim.class);
            t.geometry.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
            // une image tous les +0x2C ticks ($55148)
            byte[] desc = level.objects().descriptor(t.number);
            float period = desc != null && (desc[0x2C] & 0xFF) > 0 ? (desc[0x2C] & 0xFF) / 50f : 1f / DEATH_FPS;
            t.geometry.addControl(new SpriteAnim(frames, period, true, false));
            byte[] d = level.objects().descriptor(t.number);
            if (d != null && (d[0x28] & 0xFF) > 0) {
                // $578D6 : un objet dont la fiche a un rayon rejoint la liste des explosions
                queueBlast(t.center, d[0x28] & 0xFF, d[0x29] & 0xFF, d[0x2A] & 0xFF,
                        "explosion de l'objet " + Integer.toHexString(t.number));
            }
        }
    }

    /**
     * Explosion en attente : le jeu traite sa liste ($56458) au plus une fois toutes les 17
     * ticks ($555C4), d'ou le court delai avant les degats et les explosions en chaine.
     */
    private record Blast(int cx, int cz, int side, int health, int energy, String by, float[] t) {
    }

    private final List<Blast> blasts = new ArrayList<>();
    static final float BLAST_DELAY = 17 / 50f;

    private void queueBlast(Vector3f at, int side, int health, int energy, String by) {
        blasts.add(new Blast((int) Math.floor(at.x), (int) Math.floor(at.z), side, health, energy, by,
                new float[]{BLAST_DELAY}));
        if (sceneNode != null && !"off".equals(System.getProperty("gs.particules"))) {
            if (sparks == null) {
                sparks = new Sparks(assets, sceneNode);
            }
            sparks.burst(at, side);                     // effet de particules de jME
        }
    }

    private Sparks sparks;

    private void updateBlasts(float tpf) {
        if (blasts.isEmpty()) {
            return;
        }
        List<Blast> due = new ArrayList<>();
        for (java.util.Iterator<Blast> it = blasts.iterator(); it.hasNext();) {
            Blast b = it.next();
            b.t()[0] -= tpf;
            if (b.t()[0] <= 0) {
                due.add(b);
                it.remove();
            }
        }
        for (Blast b : due) {
            applyBlast(b);                       // peut en ajouter d'autres (chaine)
        }
    }

    /**
     * Degats de zone ($555F0) : carre de {@code side} cases (+0x28) centre sur la case de
     * l'explosion ; une cible a la distance de Manhattan m (en cases) perd
     * (+0x29 << 12) / (m * 256 / side) en resistance et (+0x2A << 12) / (...) en energie.
     * La case meme de l'explosion n'est pas touchee (division par zero evitee, $556A6).
     */
    private void applyBlast(Blast b) {
        System.out.printf(java.util.Locale.ROOT, "Explosion en (%d,%d) : carre de %d, degats %d / energie %d%n",
                b.cx(), b.cz(), b.side(), b.health(), b.energy());
        int half = b.side() / 2;
        int x0 = b.cx() - half;
        int z0 = b.cz() - half;
        for (Target t : new ArrayList<>(targets)) {
            if (!t.alive() || !t.blastable) {
                continue;
            }
            int[] cell = cellOf(t.center);
            int k = blastScale(b, cell[0], cell[1], x0, z0);
            if (Boolean.getBoolean("gs.debugblast") && Math.abs(cell[0] - b.cx()) + Math.abs(cell[1] - b.cz()) < 6) {
                System.out.println("  cible " + Integer.toHexString(t.number) + " " + cell[0] + "," + cell[1] + " k " + k + " hp " + t.hp);
            }
            if (k > 0) {
                damage(t, (b.health() << 12) / k, (b.energy() << 12) / k);
            }
        }
        int k = blastScale(b, (int) Math.floor(player.x), (int) Math.floor(player.z), x0, z0);
        if (k > 0 && playerHit != null && b.health() > 0) {
            playerHit.hit((b.health() << 12) / k, b.by());
        }
    }

    private static int[] cellOf(Vector3f v) {
        return new int[]{(int) Math.floor(v.x), (int) Math.floor(v.z)};
    }

    /** m * 256 / side pour une case du carre, 0 hors du carre ou sur la case centrale. */
    private static int blastScale(Blast b, int x, int z, int x0, int z0) {
        if (x < x0 || z < z0 || x >= x0 + b.side() || z >= z0 + b.side()) {
            return 0;
        }
        int m = Math.abs(x - b.cx()) + Math.abs(z - b.cz());
        return m * 256 / Math.max(1, b.side());
    }

    /** Projectiles et explosions crees pendant la mise a jour des projectiles. */
    private final List<Projectile> pendingProjectiles = new ArrayList<>();

    // ---------------------------------------------------------------- scripts

    /**
     * Sources d'ambiance posees par les scripts (action 21 : objet dynamique 0xD80 + n
     * dont la table de sons 0xDA0 donne le son joue en boucle ; 32 emplacements reutilises
     * en anneau, $56388).
     */
    private final fov.gs.engine.audio.AudioNode[] ambient = new fov.gs.engine.audio.AudioNode[32];
    private final int[] ambientCell = new int[32];
    private int ambientNext;

    void startAmbient(int cell, int sound) {
        if (sounds == null) {
            return;
        }
        int slot = ambientNext++ & 31;
        sounds.stop(ambient[slot]);
        ambient[slot] = sounds.loop(sound,
                new Vector3f(cell % LevelMap.WIDTH + 0.5f, EYE_HEIGHT, cell / LevelMap.WIDTH + 0.5f));
        ambientCell[slot] = cell;
    }

    /** Action 22 : retire la source d'ambiance de la case. */
    void stopAmbient(int cell) {
        for (int i = 0; i < ambient.length; i++) {
            if (ambient[i] != null && ambientCell[i] == cell) {
                sounds.stop(ambient[i]);
                ambient[i] = null;
            }
        }
    }

    /** Arrete toutes les ambiances (sortie du niveau). */
    void stopAllAmbient() {
        for (int i = 0; i < ambient.length; i++) {
            if (ambient[i] != null && sounds != null) {
                sounds.stop(ambient[i]);
            }
            ambient[i] = null;
        }
    }

    /** Cases des portes verrouillees contre lesquelles le joueur a bute depuis le dernier appel. */
    private final java.util.Set<Integer> touchedLocked = new java.util.HashSet<>();
    /** Cases des portes que le joueur vient d'ouvrir en les poussant. */
    private final java.util.Set<Integer> openedDoors = new java.util.HashSet<>();

    java.util.Set<Integer> takeOpenedDoors() {
        java.util.Set<Integer> out = new java.util.HashSet<>(openedDoors);
        openedDoors.clear();
        return out;
    }

    private boolean switchUsed;
    /** Bandes murales changees par les interrupteurs et les scripts. */
    private final Map<Integer, Integer> stripOverride = new HashMap<>();

    /** Portes verrouillees touchees par le joueur depuis le dernier appel (remis a zero). */
    java.util.Set<Integer> takeTouchedLockedDoors() {
        java.util.Set<Integer> out = new java.util.HashSet<>(touchedLocked);
        touchedLocked.clear();
        return out;
    }

    /** Un interrupteur a-t-il ete actionne depuis le dernier appel (remis a zero) ? */
    boolean takeSwitchUsed() {
        boolean b = switchUsed;
        switchUsed = false;
        return b;
    }

    /** Porte couvrant la case (rangee * 256 + colonne), null sinon. */
    Door doorAt(int cell) {
        for (Door d : doors) {
            if (d.cells.contains(cell)) {
                return d;
            }
        }
        return null;
    }

    void playSound(int sound, Vector3f where) {
        if (sounds != null) {
            sounds.play(sound, where);
        }
    }

    /** Son d'arme, joue sur la fiche Explode 0x100 + 64 n de l'arme ($54B4E, non spatialise). */
    void weaponSound(ObjectFrames.SoundEvent event, int item, Vector3f where) {
        if (sounds == null || item < 0) {
            return;
        }
        int template = fov.gs.data.Level.EXPLODE_FIRST + item * 64;
        ObjectFrames of = level.spritesFor(template);
        if (of != null) {
            sounds.play(of.sound(event, level.spriteIndex(template)), where);
        }
    }

    void playDoorSound(Door d, boolean opening) {
        if (sounds != null) {
            sounds.play(opening ? d.openSound : d.closeSound, d.center);
        }
    }

    int wallStripAt(int cell) {
        Integer o = stripOverride.get(cell);
        return o != null ? o : LevelMap.wallStrip(level.map().wallCell(cell % LevelMap.WIDTH, cell / LevelMap.WIDTH));
    }

    /**
     * Change la bande murale d'une case ; a l'ecran, seuls changent les interrupteurs et les
     * cases annoncees par {@link #setScriptCells} (les autres murs sont fusionnes). Faux sinon.
     */
    boolean setWallStrip(int cell, int strip) {
        stripOverride.put(cell, strip);
        int tex = strip / WallTextures.STRIPS_PER_TEXTURE;
        ScriptWall wall = scriptWalls.get(cell);
        if (wall != null) {
            if (level.walls().exists(tex)) {
                drawScriptWall(wall, cell, strip);
            }
            return true;
        }
        for (Switch sw : switches) {
            if (sw.cells.contains(cell)) {
                if (sw.texture != tex && level.walls().exists(tex)) {
                    sw.texture = tex;
                    sw.geometry.setMaterial(wallMaterial(tex));
                }
                return true;
            }
        }
        return false;
    }

    /** Cible (objet destructible ou ennemi) placee sur la case, null sinon. */
    Target targetAt(int cell) {
        for (Target t : targets) {
            if (t.startCell == cell) {
                return t;
            }
        }
        return null;
    }

    void destroyAt(int cell) {
        Target t = targetAt(cell);
        if (t != null && t.alive()) {
            destroy(t);
        }
    }

    int enemiesAlive() {
        int n = 0;
        for (Target t : targets) {
            if (t instanceof EnemyActor && t.alive()) {
                n++;
            }
        }
        return n;
    }

    boolean enemyAlive(int startCell) {
        Target t = targetAt(startCell);
        return t instanceof EnemyActor && t.alive();
    }

    private boolean closedDoorAt(int key) {
        for (Door door : doors) {
            if (!door.isPassable() && door.cells.contains(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Affiche l'image {@code frame} sur un sprite en billboard : materiau et taille du quad
     * (les images d'une animation n'ont pas toutes la meme largeur). Image vide : masque.
     */
    void setSpriteFrame(Geometry g, int frame) {
        Material m = frame < 0 ? null : spriteMaterial(frame);
        if (m == null) {
            g.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
            return;
        }
        g.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
        if (g.getMaterial() != m) {
            float[] wh = spriteSizes.get(frame);
            g.setMaterial(m);
            g.setQueueBucket(bucketOf(m));
            g.setMesh(new Quad(wh[0], wh[1]));
            g.setLocalTranslation(-wh[0] / 2, 0, 0);
        }
    }

    /**
     * Animation d'un sprite par numeros d'image : en boucle, a phase aleatoire, ou une
     * seule fois en gardant la derniere image (destruction).
     */
    private final class SpriteAnim extends AbstractControl {
        private final List<Integer> frames;
        private final float period;
        private final boolean once;
        private float t;

        SpriteAnim(List<Integer> frames, float period, boolean once, boolean randomPhase) {
            this.frames = frames;
            this.period = period;
            this.once = once;
            this.t = randomPhase ? (float) Math.random() * period * frames.size() : 0;
        }

        @Override
        protected void controlUpdate(float tpf) {
            t += tpf;
            int i = (int) (t / period);
            i = once ? Math.min(frames.size() - 1, i) : i % frames.size();
            setSpriteFrame((Geometry) spatial, frames.get(i));
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    /**
     * Image d'un ennemi selon l'angle de vue et son etat : colonne = direction (0 = de
     * face, 2 = profil tourne vers la droite de l'ecran, 4 = de dos), rangee 0 au repos,
     * 5 touche, 7 = sequence de mort (images 56 a 63).
     */
    /** Code « goldbeer » : la boucle des ennemis ne tourne plus ; « sober » la relance. */
    private boolean enemiesFrozen;

    void setEnemiesFrozen(boolean f) {
        enemiesFrozen = f;
    }

    private final class EnemyControl extends AbstractControl {
        private final EnemyActor a;

        EnemyControl(EnemyActor a) {
            this.a = a;
        }

        @Override
        protected void controlUpdate(float tpf) {
            // le comportement est dans EnemyBrain (ticks de 1/50 s) ; ici, la mort et le tir affiches
            if (a.shootT > 0) {
                a.shootT -= tpf;
            }
            if (!a.alive()) {
                a.deadT += tpf;
            }
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            int frame;
            if (!a.alive()) {
                frame = a.deathFirst + Math.min(7, (int) (a.deadT * DEATH_FPS));
            } else {
                // comme le jeu ($55794) : secteur de 1/8 de tour (arrondi : +$60, /$C0) entre
                // l'angle de VUE du joueur et l'angle de l'ennemi, pas la direction ennemi ->
                // camera ; un ennemi au bord de l'ecran garde l'image d'un ennemi au centre
                Camera cam = vp.getCamera();
                Vector3f c = cam.getDirection().negate();
                c.y = 0;
                if (c.lengthSquared() < 1e-6f) {
                    return;
                }
                c.normalizeLocal();
                // droite de l'observateur qui regarde l'ennemi : (-c) x haut = (c.z, 0, -c.x)
                float side = a.facing.x * c.z - a.facing.z * c.x;
                float front = a.facing.dot(c);
                int col = Math.floorMod(Math.round(FastMath.atan2(side, front) / FastMath.QUARTER_PI),
                        ObjectFrames.DIRECTIONS);
                // rangee (bits 3-5 de l'image) : 0-3 pas de marche (avance a chaque case,
                // $57E08), 4 tir (0x20), 5 touche (0x28), 6 etourdi (0x30)
                int row = a.pose >= 0 ? a.pose : a.walkStep;
                frame = a.number + row * ObjectFrames.DIRECTIONS + col;
            }
            setSpriteFrame((Geometry) spatial, frame);
        }
    }

    /**
     * Porte ou panneau 0x0Dxx, dans son etat ferme (premiere image du type), comme le jeu :
     * au chargement ($5E858) chaque case du panneau devient un morceau (pas +1 le long de X,
     * +0x100 le long de Z, aucun pas : une seule case), rattache a un objet maitre ; au rendu
     * ($549E2-$54A96), un rayon qui entre dans la case d'un morceau note pour le maitre le
     * point d'entree : le panneau est dessine sur le bord de ses cases par ou entre le regard.
     * C'est donc une boite des cases du panneau dont on ne voit que les faces tournees vers
     * la camera (une ou deux) ; deux panneaux voisins (casiers d00 sur deux rangees) se
     * montrent l'un a travers l'autre.
     *
     * <p>Colonne de l'image ($54A34-$54A48) : le morceau i (+0x2E, numerote depuis la case de
     * depart le long du pas) donne {@code i*32 + fraction*32}, la fraction etant celle de la
     * coordonnee du monde le long du bord traverse (z pour un bord en x constant, x pour un
     * bord en z constant), sans retournement selon le cote ; l'afficheur ($55DD8) lit avec
     * elle la table des colonnes de l'image (indice x2). Les murs prennent la meme fraction
     * ($5D142 : colonne*128 dans la bande, rangee a l'envers) : ici u croit donc vers +X et
     * +Z sur toutes les faces, la ou les murs decroissent. Les images font 128 colonnes : un
     * panneau de 2 cases n'en montre que la moitie gauche.
     */
    private boolean addPanel(Node node, LevelMap.Placement p) {
        Material m = spriteMaterial(p.type());
        if (m == null) {
            return false;
        }
        float[] wh = spriteSizes.get(p.type());
        int n = Math.max(1, p.panelWidth());
        boolean alongZ = p.panelAlongZ() && !p.panelAlongX();
        int cells = p.panelAlongX() || p.panelAlongZ() ? n : 1;
        float x0 = p.column();
        float z0 = p.row();
        float x1 = alongZ ? x0 + 1 : x0 + cells;
        float z1 = alongZ ? z0 + cells : z0 + 1;
        float k = 1f / wh[0];                                // u par unite (32 texels)
        float uLong = cells * k;
        Vector3f up = new Vector3f(0, wh[1], 0);
        MeshBuilder mb = new MeshBuilder();
        // faces tournees vers l'exterieur : nord (-Z), sud (+Z), ouest (-X), est (+X)
        Vector3f nA = new Vector3f(x1, 0, z0);
        Vector3f nB = new Vector3f(x0, 0, z0);
        Vector3f sA = new Vector3f(x0, 0, z1);
        Vector3f sB = new Vector3f(x1, 0, z1);
        Vector3f wA = new Vector3f(x0, 0, z0);
        Vector3f wB = new Vector3f(x0, 0, z1);
        Vector3f eA = new Vector3f(x1, 0, z1);
        Vector3f eB = new Vector3f(x1, 0, z0);
        if (!alongZ) {
            // nord et sud : u = (x - x0)*k ; ouest : morceau 0, u = (z - z0)*k ;
            // est : morceau n-1, u = (n-1 + z - z0)*k
            quadUp(mb, nA, nB, up, uLong, 0);
            quadUp(mb, sA, sB, up, 0, uLong);
            quadUp(mb, wA, wB, up, 0, k);
            quadUp(mb, eA, eB, up, uLong, uLong - k);
        } else {
            // ouest et est : u = (z - z0)*k ; nord : morceau 0, u = (x - x0)*k ;
            // sud : morceau n-1, u = (n-1 + x - x0)*k
            quadUp(mb, wA, wB, up, 0, uLong);
            quadUp(mb, eA, eB, up, uLong, 0);
            quadUp(mb, nA, nB, up, k, 0);
            quadUp(mb, sA, sB, up, uLong - k, uLong);
        }
        Geometry g = new Geometry("porte" + Integer.toHexString(p.type()), mb.build());
        g.setMaterial(m);
        g.setQueueBucket(bucketOf(m));
        node.attachChild(g);
        ObjectFrames.ObjectType ot = level.objects().objectType(p.type());
        if (ot.triggered()) {
            Door door = new Door(frameMaterials(ot), framePeriod(p.type(), 1f / DOOR_FPS),
                    new Vector3f((x0 + x1) / 2, WALL_HEIGHT / 2, (z0 + z1) / 2),
                    level.objects().sound(ObjectFrames.SoundEvent.OPEN, p.type()),
                    level.objects().sound(ObjectFrames.SoundEvent.CLOSE, p.type()));
            for (int i = 0; i < cells; i++) {
                int cx = alongZ ? p.column() : p.column() + i;
                int cz = alongZ ? p.row() + i : p.row();
                door.addCell(cx, cz);
            }
            g.addControl(door);
            doors.add(door);
        } else {
            animate(g, ot);
        }
        return true;
    }

    /** Quadrilatere vertical de a a b (vu de face, a a gauche), u de ua a ub. */
    private static void quadUp(MeshBuilder mb, Vector3f a, Vector3f b, Vector3f up, float ua, float ub) {
        mb.quad(a, b, b.add(up), a.add(up), ua, 0, ub, 0, ub, 1, ua, 1);
    }

    /**
     * Objet solide qui n'est pas une porte : sa case (ou ses cases pour un panneau) et
     * leurs 4 voisines deviennent infranchissables. Les portes le gerent elles-memes.
     */
    private void markSolid(LevelMap.Placement p) {
        ObjectFrames of = level.objects();
        boolean known = (p.type() <= 0xFF || p.isPanel()) && of.exists(p.type());
        if (!known) {
            return;
        }
        ObjectFrames.ObjectType ot = of.objectType(p.type());
        if (!ot.solid() || (p.isPanel() && ot.triggered())) {
            return;
        }
        int w = p.isPanel() && (p.panelAlongX() || p.panelAlongZ()) ? p.panelWidth() : 1;
        for (int i = 0; i < w; i++) {
            int x = p.panelAlongX() ? p.column() + i : p.column();
            int z = p.panelAlongZ() ? p.row() + i : p.row();
            int key = z * LevelMap.WIDTH + x;
            for (int k : new int[]{key, key - 1, key + 1, key - LevelMap.WIDTH, key + LevelMap.WIDTH}) {
                addSolid(k);
                lastSolid.add(k);
            }
        }
    }

    /** Cases ajoutees par le dernier appel a markSolid (pour les cibles destructibles). */
    private final List<Integer> lastSolid = new ArrayList<>();

    private void addSolid(int key) {
        solidCells.merge(key, 1, Integer::sum);
    }

    private void removeSolid(int key) {
        solidCells.computeIfPresent(key, (k, n) -> n > 1 ? n - 1 : null);
    }

    /**
     * Animations permanentes : boucle (bit 3) ou intervalles aleatoires (bit 4). Une image
     * vide dans l'animation eteint l'objet (clignotement).
     */
    /**
     * Duree d'une image d'animation de l'objet {@code type} : +0x2C ticks de sa fiche, comme
     * le fait le jeu pour tout objet anime ($55148) ; {@code fallback} si la fiche n'en donne pas.
     */
    private float framePeriod(int type, float fallback) {
        try {
            byte[] d = level.objects().descriptor(type);
            int t = d == null ? 0 : d[0x2C] & 0xFF;
            return t > 0 ? t / TICKS_PER_SECOND : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private void animate(Geometry g, ObjectFrames.ObjectType ot) {
        if (!ot.hasIdleAnimation() || ot.triggered()) {
            return;
        }
        float period = ot.loops() ? framePeriod(ot.number(), 1f / IDLE_FPS)
                : Math.abs(ot.period()) / TICKS_PER_SECOND;
        if (g.getMesh() instanceof Quad) {
            // billboard : la taille du quad suit chaque image
            List<Integer> frames = new ArrayList<>();
            for (int f = ot.idleFirst(); f <= ot.idleLast(); f++) {
                frames.add(f);
            }
            g.addControl(new SpriteAnim(frames, period, false, ot.randomlyAnimated()));
        } else {
            // panneau plat : son maillage est fixe, seule la texture change
            g.addControl(new FrameCycler(frameMaterials(ot), period, ot.randomlyAnimated()));
        }
    }

    private List<Material> frameMaterials(ObjectFrames.ObjectType ot) {
        List<Material> mats = new ArrayList<>();
        for (int f = ot.idleFirst(); f <= ot.idleLast(); f++) {
            mats.add(spriteMaterial(f));
        }
        return mats;
    }

    /**
     * Ouvre les portes fermees dont le centre est a moins de {@code reach} unites ; renvoie
     * leur nombre. Une porte verrouillee par le script reste fermee ; si c'est le joueur
     * qui pousse, elle est notee comme touchee ($53858 : le jeu retient la porte en $563E8).
     */
    int openDoorsNear(Vector3f where, float reach) {
        return openDoorsNear(where, reach, true);
    }

    int openDoorsNear(Vector3f where, float reach, boolean byPlayer) {
        int n = 0;
        for (Door d : doors) {
            float dx = d.center.x - where.x;
            float dz = d.center.z - where.z;
            if (dx * dx + dz * dz > reach * reach) {
                continue;
            }
            if (d.locked) {
                if (byPlayer && d.state() == Door.State.CLOSED) {
                    touchedLocked.addAll(d.cells);
                }
                continue;
            }
            if (d.open()) {
                if (byPlayer) {
                    openedDoors.addAll(d.cells);
                }
                if (sounds != null) {
                    sounds.play(d.openSound, d.center);
                }
                n++;
            }
        }
        return n;
    }

    int lockedDoorCount() {
        int n = 0;
        for (Door d : doors) {
            n += d.locked ? 1 : 0;
        }
        return n;
    }

    int doorCount() {
        return doors.size();
    }

    /**
     * Le centre du joueur peut-il etre dans la case (x, z) ? Grille, objets solides (case et
     * 4 voisines) et portes qui ne sont pas grandes ouvertes.
     */
    LevelMap levelMap() {
        return level.map();
    }

    /** Cases bloquees qui changent : objets solides et portes fermees (pour la physique). */
    java.util.Set<Integer> dynamicBlockedCells() {
        java.util.Set<Integer> out = new java.util.HashSet<>(solidCells.keySet());
        for (Door d : doors) {
            if (!d.isPassable()) {
                out.addAll(d.blocked);
            }
        }
        return out;
    }

    /** Ennemis vivants. */
    List<EnemyActor> livingEnemies() {
        List<EnemyActor> out = new ArrayList<>();
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                out.add(e);
            }
        }
        return out;
    }

    boolean isWalkable(int x, int z) {
        if (!level.map().isWalkable(x, z)) {
            return false;
        }
        int key = z * LevelMap.WIDTH + x;
        if (solidCells.containsKey(key)) {
            return false;
        }
        for (Door d : doors) {
            if (!d.isPassable() && d.blocked.contains(key)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Fermeture automatique : une porte ouverte depuis {@link #DOOR_OPEN_SECONDS} se
     * referme si le joueur n'est pas dans sa zone (cases et voisines).
     */
    /** Temps accumule pour les ticks de l'IA (1/50 s, boucle $57A32 appelee par $54B18). */
    private float aiClock;

    private void tickEnemies(float tpf) {
        if (enemiesFrozen || level.map().nodeCount() == 0) {
            return;                                    // $57A32 : pas de graphe, pas d'IA
        }
        aiClock = Math.min(aiClock + tpf, 0.1f);
        List<EnemyActor> alive = new ArrayList<>();
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive()) {
                alive.add(e);
            }
        }
        brain.setListeners(alive);
        while (aiClock >= 1f / TICKS_PER_SECOND) {
            aiClock -= 1f / TICKS_PER_SECOND;
            for (EnemyActor e : alive) {
                if (e.alive()) {
                    e.prevX = e.center.x;
                    e.prevZ = e.center.z;
                    brain.tick(e);
                    if (e.moving) {
                        e.walkT += 1f / TICKS_PER_SECOND;
                    }
                }
            }
        }
        // affichage entre deux ticks : sans interpolation, les ennemis avancent par a-coups
        // (50 ticks par seconde pour 60 images)
        float k = aiClock * TICKS_PER_SECOND;
        for (EnemyActor e : alive) {
            if (e.prevX == 0 && e.prevZ == 0) {
                e.prevX = e.center.x;
                e.prevZ = e.center.z;
            }
            e.pivot.setLocalTranslation(e.prevX + (e.center.x - e.prevX) * k, 0, e.prevZ + (e.center.z - e.prevZ) * k);
            e.facing = EnemyBrain.direction(e.heading);
        }
    }

    /**
     * Image laissee apres la destruction. Le jeu efface les bits 2, 4, 5 et 6 de +0x23 au
     * debut de la destruction ($57968) ; a la fin ($551A8, $553D0) il retire l'objet de sa
     * case ($532D0) si le bit 1 de +0x23 est pose (baril 0x21 du niveau 01 : ses flammes
     * s'eteignent), sinon l'objet reste sur sa derniere image de destruction (debris).
     */
    private int finalFrame(Target t) {
        if ((descriptorByte(t.number, 0x23) & 0x02) != 0) {
            return -1;
        }
        // $55166 : l'image suivante (+1) depasse +0x1E ou manque -> $55178 (subq #1 : on
        // reste sur la derniere image de destruction). L'image +1 est souvent un autre objet.
        int f = t.destroyLast;
        ObjectFrames of = level.spritesFor(f);
        return of.visible(level.spriteIndex(f)) ? f : -1;
    }

        private int descriptorByte(int number, int offset) {
        try {
            byte[] d = level.objects().descriptor(number);
            return d == null ? 0 : d[offset] & 0xFF;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** IA d'origine des ennemis. */
    private final EnemyBrain brain = new EnemyBrain(new EnemyBrain.World() {
        @Override
        public LevelMap map() {
            return level.map();
        }

        @Override
        public Vector3f player() {
            return player;
        }

        @Override
        public boolean walkable(int x, int z) {
            return isWalkable(x, z);
        }

        @Override
        public boolean lineOfSight(Vector3f a, Vector3f b) {
            return LevelScene.this.lineOfSight(a, b);
        }

        @Override
        public boolean fire(EnemyActor a, Vector3f dir) {
            if (a.weapon == null) {
                return false;
            }
            String by = "ennemi " + Integer.toHexString(a.number);
            // le projectile part de la case de l'ennemi ($5897C) ; son equipe l'epargne
            Vector3f from = new Vector3f(a.center.x, EYE_HEIGHT - 0.4f, a.center.z);
            a.shootT = 0.3f;
            return launch(from, dir, a.weapon, a, by);
        }

        @Override
        public void sound(EnemyActor a, ObjectFrames.SoundEvent event) {
            if (sounds != null) {
                sounds.play(level.objects().sound(event, a.number), a.center);
            }
        }

        @Override
        public boolean openDoorAt(int cell) {
            Door d = doorAt(cell);
            if (d == null || d.locked) {
                return false;
            }
            if (d.open() && sounds != null) {
                sounds.play(d.openSound, d.center);
            }
            return true;
        }

        @Override
        public void kill(EnemyActor a) {
            a.hp = 0;
            destroy(a);
        }
    });

    void update(Vector3f playerPos, float tpf) {
        player.set(playerPos.x, 0, playerPos.z);
        tickEnemies(tpf);
        updateProjectiles(tpf);
        updateBlasts(tpf);
        int key = (int) Math.floor(playerPos.z) * LevelMap.WIDTH + (int) Math.floor(playerPos.x);
        checkPickups();
        // manuel : « doors are not a problem to enemies » - un ennemi en chasse ouvre les
        // portes qu'il touche
        for (Target t : targets) {
            if (t instanceof EnemyActor e && e.alive() && e.alerted && e.moving) {
                openDoorsNear(e.center, 1.5f, false);
            }
        }
        for (Door d : doors) {
            if (d.openTime() >= DOOR_OPEN_SECONDS && !d.blocked.contains(key) && d.close() && sounds != null) {
                sounds.play(d.closeSound, d.center);
            }
        }
    }

    /** Branche la lecture des sons (portes...). */
    void setSounds(Sounds sounds) {
        this.sounds = sounds;
    }

    /** Table de LevelNN.Alpha des sprites « verre » en mode 24 bits ({@link GlassFilter}). */
    static final int GLASS_TABLE = 15;
    /** Vrai si le filtre {@link GlassFilter} est en place (mode 24 bits et post-traitement). */
    private final boolean glass;

    /** Assombrissement du decor, partage avec les sprites a table ; null : sans post-traitement. */
    private ShadeFilter shade;

    void setShade(ShadeFilter s) {
        shade = s;
    }

    /**
     * File de rendu d'un sprite : Translucent pour le verre (que GlassFilter retire) et les
     * sprites a table (dessines apres l'assombrissement par le TranslucentBucketFilter).
     */
    private RenderQueue.Bucket bucketOf(Material m) {
        String def = m == null ? null : m.getMaterialDef().getAssetName();
        return def != null && (def.endsWith("GlassMask.j3md") || def.endsWith("SpriteShade.j3md"))
                ? RenderQueue.Bucket.Translucent : RenderQueue.Bucket.Transparent;
    }

    /** Sprite en billboard pose sur le sol ; null si l'image manque. */
    private Geometry billboard(Node node, int frame, float x, float z) {
        Material m = spriteMaterial(frame);
        if (m == null) {
            return null;
        }
        float[] wh = spriteSizes.get(frame);
        Geometry g = new Geometry("sprite" + Integer.toHexString(frame), new Quad(wh[0], wh[1]));
        g.setMaterial(m);
        g.setQueueBucket(bucketOf(m));
        // Quad : origine en bas a gauche ; centre horizontalement dans un pivot
        g.setLocalTranslation(-wh[0] / 2, 0, 0);
        Node pivot = new Node();
        pivot.attachChild(g);
        pivot.setLocalTranslation(x, 0, z);
        BillboardControl bc = new BillboardControl();
        // plan parallele a l'ecran, comme un moteur a lancer de rayons qui trace le sprite a la
        // distance de son centre : un sprite decentre ne coupe plus les murs voisins en biais
        // (vue toujours horizontale : equivalent a un axe vertical)
        bc.setAlignment(BillboardControl.Alignment.Screen);
        pivot.addControl(bc);
        node.attachChild(pivot);
        return g;
    }

    private Material spriteMaterial(int frame) {
        return spriteMaterials.computeIfAbsent(frame, f -> {
            ObjectFrames of = level.spritesFor(f);
            int local = level.spriteIndex(f);
            if (!of.visible(local)) {
                return null;
            }
            try {
                ObjectFrames.Frame fr = of.frame(local);
                spriteSizes.put(f, new float[]{fr.image().width() / TEXELS_PER_UNIT,
                    fr.image().height() / TEXELS_PER_UNIT});
                int table = fr.flags() & 0xFF;
                Material made = makeSpriteMaterial(fr, table);
                if (made != null && f >= PANEL_FIRST && f < PANEL_END) {
                    // panneaux : boite dont seules les faces d'entree du regard se voient
                    made.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Back);
                }
                return made;
            } catch (GsFormatException e) {
                return null;
            }
        });
    }

    private static final int PANEL_FIRST = 0xD00;
    private static final int PANEL_END = 0xD80;

    private Material makeSpriteMaterial(ObjectFrames.Frame fr, int table) {
        if (table == GLASS_TABLE && glass) {
            // mode 24 bits : la forme seulement, l'effet est fait par GlassFilter
            Material m = new Material(assets, "fov/gs/game/GlassMask.j3md");
            m.setTexture("ColorMap", Textures.sprite(fr, level.palette()));
            return m;
        }
        if (table == 0 || !level.alpha().exists(table)) {
            return unshaded(Textures.sprite(fr, level.palette()), true);
        }
        // Image melangee au decor par la table LevelNN.Alpha designee par son octet
        // d'en-tete, reproduite par un melange alpha ajuste sur la table.
        if (shade != null) {
            // assombrie a sa distance, dessinee apres l'assombrissement du decor
            Material m = new Material(assets, "fov/gs/game/SpriteShade.j3md");
            m.setTexture("ColorMap", Textures.blended(fr, level.palette(), level.alpha(), table));
            shade.bind(m);
            return m;
        }
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        // texture en couleurs prémultipliées : les tables presque additives (feu)
        // gardent leur teinte ; pas de seuil d'alpha, un pixel additif a alpha ~ 0
        m.setTexture("ColorMap", Textures.blended(fr, level.palette(), level.alpha(), table));
        RenderState rs = m.getAdditionalRenderState();
        rs.setBlendMode(RenderState.BlendMode.PremultAlpha);
        rs.setDepthWrite(false);
        rs.setFaceCullMode(RenderState.FaceCullMode.Off);
        return m;
    }

    // ---------------------------------------------------------------- controles

    /**
     * Porte : fermee, en ouverture, ouverte, en fermeture. Premiere image = fermee ; la
     * fermeture rejoue l'ouverture a l'envers. Fermee ou en mouvement, elle bloque ses cases
     * et leurs 4 voisines, comme le jeu pour les objets solides ($5E958).
     */
    static final class Door extends AbstractControl {
        enum State { CLOSED, OPENING, OPEN, CLOSING }

        private final List<Material> frames;
        final Vector3f center;
        final int openSound;
        final int closeSound;
        /** Cases couvertes (z * 256 + x). */
        final java.util.Set<Integer> cells = new java.util.HashSet<>();
        /** Cases bloquees tant que la porte n'est pas ouverte : cases + 4 voisines. */
        final java.util.Set<Integer> blocked = new java.util.HashSet<>();
        private State state = State.CLOSED;
        private float t;
        /** Verrouillee par le script du niveau (bit 7 de +0x23 dans le jeu). */
        boolean locked;

        /** Duree d'une image d'ouverture (+0x2C de la fiche de la porte). */
        private final float framePeriod;

        Door(List<Material> frames, float framePeriod, Vector3f center, int openSound, int closeSound) {
            this.frames = frames;
            this.framePeriod = framePeriod;
            this.center = center;
            this.openSound = openSound;
            this.closeSound = closeSound;
        }

        void addCell(int x, int z) {
            int key = z * LevelMap.WIDTH + x;
            cells.add(key);
            blocked.add(key);
            blocked.add(key - 1);
            blocked.add(key + 1);
            blocked.add(key - LevelMap.WIDTH);
            blocked.add(key + LevelMap.WIDTH);
        }

        State state() {
            return state;
        }

        private float duration() {
            return frames.size() * framePeriod;
        }

        /** Faux si la porte n'est pas fermee. */
        boolean open() {
            if (state != State.CLOSED) {
                return false;
            }
            state = State.OPENING;
            t = 0;
            return true;
        }

        /** Faux si la porte n'est pas grande ouverte. */
        boolean close() {
            if (state != State.OPEN) {
                return false;
            }
            state = State.CLOSING;
            t = 0;
            return true;
        }

        /** Franchissable seulement grande ouverte. */
        boolean isPassable() {
            return state == State.OPEN;
        }

        /** Temps passe grande ouverte. */
        float openTime() {
            return state == State.OPEN ? t : 0;
        }

        @Override
        protected void controlUpdate(float tpf) {
            if (state == State.CLOSED) {
                return;
            }
            t += tpf;
            int last = frames.size() - 1;
            int i;
            switch (state) {
                case OPENING -> {
                    i = Math.min(last, (int) (t / framePeriod));
                    if (t >= duration()) {
                        state = State.OPEN;
                        t = 0;
                    }
                }
                case CLOSING -> {
                    i = Math.max(0, last - (int) (t / framePeriod));
                    if (t >= duration()) {
                        state = State.CLOSED;
                        i = 0;
                    }
                }
                default -> i = last;
            }
            Material m = frames.get(i);
            if (m == null) {
                spatial.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
            } else {
                spatial.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
                ((Geometry) spatial).setMaterial(m);
            }
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    /** Fait defiler des materiaux a cadence fixe (animations de sol et d'objets). */
    private static final class FrameCycler extends AbstractControl {
        private final List<Material> frames;
        private final float period;
        private float t;

        FrameCycler(List<Material> frames, float period) {
            this(frames, period, false);
        }

        /** @param randomPhase depart a un instant aleatoire (objets a intervalles aleatoires) */
        FrameCycler(List<Material> frames, float period, boolean randomPhase) {
            this.frames = frames;
            this.period = period;
            this.t = randomPhase ? (float) Math.random() * period * frames.size() : 0;
        }

        @Override
        protected void controlUpdate(float tpf) {
            t += tpf;
            int i = (int) (t / period) % frames.size();
            Material m = frames.get(i);
            if (m == null) {
                spatial.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Always);
            } else {
                spatial.setCullHint(fov.gs.engine.scene.Spatial.CullHint.Inherit);
                ((Geometry) spatial).setMaterial(m);
            }
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }

    // ---------------------------------------------------------------- outils

    private Material unshaded(Texture2D tex, boolean cutout) {
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", tex);
        if (cutout) {
            m.setFloat("AlphaDiscardThreshold", 0.5f);
            m.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        }
        return m;
    }

    /** Accumule des quadrilateres dans un maillage unique. */
    private static final class MeshBuilder {
        private final List<Float> pos = new ArrayList<>();
        private final List<Float> uv = new ArrayList<>();
        private final List<Integer> idx = new ArrayList<>();

        boolean isEmpty() {
            return idx.isEmpty();
        }

        void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                float ua, float va, float ub, float vb, float uc, float vc, float ud, float vd) {
            int base = pos.size() / 3;
            for (Vector3f p : new Vector3f[]{a, b, c, d}) {
                pos.add(p.x);
                pos.add(p.y);
                pos.add(p.z);
            }
            float[] t = {ua, va, ub, vb, uc, vc, ud, vd};
            for (float f : t) {
                uv.add(f);
            }
            int[] tri = {base, base + 1, base + 2, base, base + 2, base + 3};
            for (int i : tri) {
                idx.add(i);
            }
        }

        Mesh build() {
            float[] p = new float[pos.size()];
            for (int i = 0; i < p.length; i++) {
                p[i] = pos.get(i);
            }
            float[] t = new float[uv.size()];
            for (int i = 0; i < t.length; i++) {
                t[i] = uv.get(i);
            }
            int[] ix = new int[idx.size()];
            for (int i = 0; i < ix.length; i++) {
                ix[i] = idx.get(i);
            }
            Mesh m = new Mesh();
            m.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(p));
            m.setBuffer(VertexBuffer.Type.TexCoord, 2, BufferUtils.createFloatBuffer(t));
            m.setBuffer(VertexBuffer.Type.Index, 3, BufferUtils.createIntBuffer(ix));
            m.updateBound();
            return m;
        }
    }
}
