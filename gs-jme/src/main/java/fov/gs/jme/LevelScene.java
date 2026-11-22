package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Texture2D;
import com.jme3.util.BufferUtils;
import fov.gs.data.FloorTextures;
import fov.gs.data.GsFormatException;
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
 * <p>Echelle : une cellule de la grille = 1 unite. Une bande de mur fait 32 colonnes de
 * texture pour une cellule ; la texture fait 128 pixels de haut, d'ou des murs de
 * {@link #WALL_HEIGHT} unites. X = colonne de la grille, Z = rangee, Y vers le haut.
 *
 * <p>Provisoire, faute d'avoir decode ces informations : sol = premiere entree de
 * Floors, plafond = la suivante ; pas d'eclairage ; sprites = image dont le numero est le
 * type de l'objet place.
 */
final class LevelScene {

    static final float WALL_HEIGHT = 4f;
    /** Pixels de sprite par unite : meme densite que les murs (32 colonnes par cellule). */
    static final float SPRITE_PIXELS_PER_UNIT = 32f;
    /** Un sol de 256 pixels couvre 8 cellules, a la densite des murs. */
    static final float FLOOR_CELLS_PER_TEXTURE = 8f;

    private final Level level;
    private final AssetManager assets;
    private int wallFaces;
    private int sprites;
    private int unknownSprites;

    LevelScene(Level level, AssetManager assets) {
        this.level = level;
        this.assets = assets;
    }

    Node build() {
        Node root = new Node("Level" + level.number());
        root.attachChild(walls());
        root.attachChild(floorAndCeiling());
        root.attachChild(sprites());
        return root;
    }

    String stats() {
        return wallFaces + " faces de mur, " + sprites + " objets, " + enemies + " ennemis ("
                + unknownSprites + " objets sans image)";
    }

    /** Hauteur des yeux : un peu moins de la moitie d'un mur. */
    static final float EYE_HEIGHT = WALL_HEIGHT * 0.45f;

    /** Depart du joueur lu dans l'en-tete du niveau. */
    Vector3f startPosition() {
        LevelMap.Start s = level.map().playerStart();
        return new Vector3f(s.x() / (float) LevelMap.CELL_UNITS, EYE_HEIGHT, s.z() / (float) LevelMap.CELL_UNITS);
    }

    /**
     * Cap jME (degres, 0 = +Z) d'un angle du jeu. Hypothese : angle 0 = +X, quart de tour
     * (384) = +Z ; au niveau 01 le joueur part ainsi face au niveau.
     */
    static float yawDegrees(int angle) {
        float theta = angle * 360f / LevelMap.FULL_TURN;
        return 90f - theta;
    }

    float startYaw() {
        return yawDegrees(level.map().playerStart().angle());
    }

    // ---------------------------------------------------------------- murs

    private Node walls() {
        LevelMap map = level.map();
        WallTextures wt = level.walls();
        Map<Integer, MeshBuilder> byTexture = new HashMap<>();
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}; // nord, sud, ouest, est
        for (int z = 0; z < LevelMap.HEIGHT; z++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                int cell = map.wallCell(x, z);
                if (!LevelMap.isTexturedWall(cell)) {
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
                    MeshBuilder mb = byTexture.computeIfAbsent(tex, t -> new MeshBuilder());
                    addWallFace(mb, x, z, d, u0, u1);
                    wallFaces++;
                }
            }
        }
        Node node = new Node("murs");
        for (Map.Entry<Integer, MeshBuilder> e : byTexture.entrySet()) {
            Geometry g = new Geometry("mur" + e.getKey(), e.getValue().build());
            g.setMaterial(unshaded(Textures.opaque(wt.texture(e.getKey()), level.palette()), false));
            node.attachChild(g);
        }
        return node;
    }

    /**
     * Face du cote {@code d} de la cellule pleine (x, z).
     *
     * <p>Les bandes d'une texture se suivent dans le sens des X ou Z croissants, quel que
     * soit le cote d'ou l'on regarde : les deux murs d'un couloir du niveau 01 (x = 118 et
     * x = 123) portent les bandes 84, 85, 86, 87 dans le meme sens. Pour que les
     * inscriptions se lisent des deux cotes, la texture est inversee sur les faces ouest et
     * sud, comme dans les moteurs a lancer de rayons de l'epoque.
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
        } else if (d[1] == 1) {    // face sud (z = z+1), normale +Z : texture inversee
            a = new Vector3f(x, 0, z + 1);
            b = new Vector3f(x + 1, 0, z + 1);
            ua = 1f - u1;
            ub = 1f - u0;
        } else if (d[0] == -1) {   // face ouest (x = x), normale -X : texture inversee
            a = new Vector3f(x, 0, z);
            b = new Vector3f(x, 0, z + 1);
            ua = 1f - u1;
            ub = 1f - u0;
        } else {                   // face est (x = x+1), normale +X
            a = new Vector3f(x + 1, 0, z + 1);
            b = new Vector3f(x + 1, 0, z);
            ua = u0;
            ub = u1;
        }
        mb.quad(a, b, b.add(0, h, 0), a.add(0, h, 0), ua, 0, ub, 0, ub, 1, ua, 1);
    }

    // ---------------------------------------------------------------- sol et plafond

    private Node floorAndCeiling() {
        LevelMap map = level.map();
        FloorTextures ft = level.floors();
        List<Integer> present = new ArrayList<>();
        for (int e = 0; e < FloorTextures.ENTRIES; e++) {
            if (ft.exists(e)) {
                present.add(e);
            }
        }
        Node node = new Node("sol-plafond");
        if (present.isEmpty()) {
            return node;
        }
        int floorEntry = present.get(0);
        int ceilEntry = present.size() > 1 ? present.get(1) : floorEntry;
        MeshBuilder floor = new MeshBuilder();
        MeshBuilder ceil = new MeshBuilder();
        float s = FLOOR_CELLS_PER_TEXTURE;
        for (int z = 0; z < LevelMap.HEIGHT; z++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                if (LevelMap.isSolid(map.wallCell(x, z))) {
                    continue;
                }
                float u0 = x / s;
                float u1 = (x + 1) / s;
                float v0 = z / s;
                float v1 = (z + 1) / s;
                floor.quad(new Vector3f(x, 0, z + 1), new Vector3f(x + 1, 0, z + 1), new Vector3f(x + 1, 0, z),
                        new Vector3f(x, 0, z), u0, v1, u1, v1, u1, v0, u0, v0);
                float h = WALL_HEIGHT;
                ceil.quad(new Vector3f(x, h, z), new Vector3f(x + 1, h, z), new Vector3f(x + 1, h, z + 1),
                        new Vector3f(x, h, z + 1), u0, v0, u1, v0, u1, v1, u0, v1);
            }
        }
        Geometry gf = new Geometry("sol", floor.build());
        gf.setMaterial(unshaded(Textures.opaque(ft.texture(floorEntry), level.palette()), false));
        Geometry gc = new Geometry("plafond", ceil.build());
        gc.setMaterial(unshaded(Textures.opaque(ft.texture(ceilEntry), level.palette()), false));
        node.attachChild(gf);
        node.attachChild(gc);
        return node;
    }

    // ---------------------------------------------------------------- sprites

    private final Map<Integer, Material> spriteMaterials = new HashMap<>();
    private final Map<Integer, float[]> spriteSizes = new HashMap<>();
    private int enemies;

    private Node sprites() {
        Node node = new Node("sprites");
        for (LevelMap.Placement p : level.map().placements()) {
            if (addSprite(node, p.type(), p.column(), p.row())) {
                sprites++;
            } else {
                unknownSprites++;
            }
        }
        // ennemis : premiere image de leur bloc de 64 (vue de face, au repos, a confirmer)
        for (LevelMap.Enemy e : level.map().enemies()) {
            if (addSprite(node, e.type(), e.column(), e.row())) {
                enemies++;
            }
        }
        return node;
    }

    int enemyCount() {
        return enemies;
    }

    /** Sprite en billboard pose sur le sol au centre de la cellule ; faux si l'image manque. */
    private boolean addSprite(Node node, int frame, int column, int row) {
        Material m = spriteMaterials.computeIfAbsent(frame, this::spriteMaterial);
        if (m == null) {
            return false;
        }
        float[] wh = spriteSizes.get(frame);
        Geometry g = new Geometry("objet" + Integer.toHexString(frame), new Quad(wh[0], wh[1]));
        g.setMaterial(m);
        g.setQueueBucket(RenderQueue.Bucket.Transparent);
        // Quad : origine en bas a gauche ; on le centre dans un noeud pivot
        g.setLocalTranslation(-wh[0] / 2, 0, 0);
        Node pivot = new Node();
        pivot.attachChild(g);
        pivot.setLocalTranslation(column + 0.5f, 0, row + 0.5f);
        BillboardControl bc = new BillboardControl();
        bc.setAlignment(BillboardControl.Alignment.AxialY);
        pivot.addControl(bc);
        node.attachChild(pivot);
        return true;
    }

    private Material spriteMaterial(int frame) {
        ObjectFrames objects = level.objects();
        if (!objects.exists(frame)) {
            return null;
        }
        try {
            ObjectFrames.Frame f = objects.frame(frame);
            spriteSizes.put(frame, new float[]{f.image().width() / SPRITE_PIXELS_PER_UNIT,
                f.image().height() / SPRITE_PIXELS_PER_UNIT});
            return unshaded(Textures.sprite(f, level.palette()), true);
        } catch (GsFormatException e) {
            return null;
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

        void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d,
                float ua, float va, float ub, float vb, float uc, float vc, float ud, float vd) {
            int base = pos.size() / 3;
            for (Vector3f p : new Vector3f[]{a, b, c, d}) {
                pos.add(p.x);
                pos.add(p.y);
                pos.add(p.z);
            }
            uv.add(ua);
            uv.add(va);
            uv.add(ub);
            uv.add(vb);
            uv.add(uc);
            uv.add(vc);
            uv.add(ud);
            uv.add(vd);
            idx.add(base);
            idx.add(base + 1);
            idx.add(base + 2);
            idx.add(base);
            idx.add(base + 2);
            idx.add(base + 3);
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
