package fr.eloane.gs.game;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.material.Material;
import fr.eloane.gs.engine.material.RenderState;
import fr.eloane.gs.engine.math.ColorRGBA;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.queue.RenderQueue;
import fr.eloane.gs.engine.scene.Geometry;
import fr.eloane.gs.engine.scene.Node;
import fr.eloane.gs.engine.scene.shape.Quad;
import fr.eloane.gs.engine.texture.Image;
import fr.eloane.gs.engine.texture.Texture;
import fr.eloane.gs.engine.texture.Texture2D;
import fr.eloane.gs.engine.texture.image.ColorSpace;
import fr.eloane.gs.engine.util.BufferUtils;
import fr.eloane.gs.data.AlphaTables;
import fr.eloane.gs.data.Level;
import fr.eloane.gs.data.LevelMap;
import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Plan portable (Verr. Maj), comme le jeu : une fenetre en haut a gauche de la vue,
 * une case par pixel du jeu, centree sur le joueur et bornee au plan. Les cases connues
 * (tampon de 256 x 128 octets : 1 = mur vu) assombrissent ou eclaircissent la vue par la
 * ligne {@code lum} de la table de LevelNN.Alpha designee par l'en-tete +0x30 ;
 * le joueur est une fleche de trois pixels de couleur 0x4F, selon son cap (huit directions).
 * Pave + / - : taille de la fenetre (8 colonnes et 4 lignes par pas) ; Ctrl + / - :
 * ligne de la table, de 0x14 a 0xC8 par pas de 2.
 *
 * <p>Remplissage : le jeu y reporte au chargement les cases dont la grille porte le bit
 * 0x0200. Comment il le complete en cours de partie n'est pas retrouve : ici, les
 * murs que le joueur voit (rayons dans son champ de vision) s'y ajoutent.
 */
final class MapOverlay {

    private static final int W = LevelMap.WIDTH;
    private static final int H = 128;

    private final AssetManager assets;
    private final Node node = new Node("plan");
    private final int screenW;
    private final int screenH;
    private final float scale;
    private byte[] known = new byte[W * H];
    private Level level;
    private int zoom;
    private int rows;
    private int lum = 0x50;
    private boolean visible;
    private Texture2D texture;
    private ByteBuffer buf;
    private boolean dirty = true;
    private float sightT;
    private int shownWindow;
    private final Geometry quad;
    private final Geometry[] marker = new Geometry[3];

    MapOverlay(AssetManager assets, int screenW, int screenH) {
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        this.scale = screenH / 250f;
        // taille de depart : la moitie de la largeur en lignes, un quart en colonnes de 8
        rows = 160;
        zoom = 40;
        buf = BufferUtils.createByteBuffer(W * H * 4);
        texture = new Texture2D(new Image(Image.Format.RGBA8, W, H, buf, ColorSpace.sRGB));
        texture.setMagFilter(Texture.MagFilter.Nearest);
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", texture);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.PremultAlpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        quad = new Geometry("plan", new Quad(1, 1));
        quad.setMaterial(m);
        quad.setQueueBucket(RenderQueue.Bucket.Gui);
        node.attachChild(quad);
        for (int i = 0; i < marker.length; i++) {
            marker[i] = new Geometry("joueur", new Quad(scale, scale));
            Material mm = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            mm.setColor("Color", ColorRGBA.White);
            marker[i].setMaterial(mm);
            marker[i].setQueueBucket(RenderQueue.Bucket.Gui);
            node.attachChild(marker[i]);
        }
        node.setLocalTranslation(0, 0, 2);
        node.setCullHint(fr.eloane.gs.engine.scene.Spatial.CullHint.Always);
    }

    Node node() {
        return node;
    }

    /** Nouveau niveau : cases deja connues (bit 0x0200 de la grille), ou etat garde. */
    void setLevel(Level lv, byte[] remembered) {
        level = lv;
        if (remembered != null && remembered.length == W * H) {
            known = remembered;
        } else {
            known = new byte[W * H];
            for (int z = 0; z < H; z++) {
                for (int x = 0; x < W; x++) {
                    if ((lv.map().wallCell(x, z) & 0x0200) != 0) {
                        known[z * W + x] = 1;
                    }
                }
            }
        }
        int p = lv.palette().rgb(0x4F);
        ColorRGBA c = new ColorRGBA((p >> 16 & 255) / 255f, (p >> 8 & 255) / 255f, (p & 255) / 255f, 1f);
        for (Geometry g : marker) {
            g.getMaterial().setColor("Color", c);
        }
        dirty = true;
    }

    /** Cases connues du niveau, a garder quand on le quitte. */
    byte[] known() {
        return known;
    }

    void toggle() {
        visible = !visible;
        node.setCullHint(visible ? fr.eloane.gs.engine.scene.Spatial.CullHint.Inherit : fr.eloane.gs.engine.scene.Spatial.CullHint.Always);
    }

    /** Pave + / - : taille de la fenetre (bornes 5 et 0x80). */
    void resize(int step) {
        int z = zoom + step;
        if (z >= 5 && z <= 0x80) {
            zoom = z;
            rows += 4 * step;
        }
    }

    /** Ctrl + / - : ligne de la table, 0x14 a 0xC8 par pas de 2. */
    void luminance(int step) {
        lum = Math.max(0x14, Math.min(0xC8, lum + 2 * step));
        dirty = true;
    }

    /** Murs vus : rayons dans le champ de vision, au plus 24 cases (approximation). */
    private void see(Vector3f pos, Vector3f dir) {
        float base = (float) Math.atan2(dir.z, dir.x);
        for (int i = -32; i <= 32; i++) {
            float a = base + i * (float) Math.toRadians(1.5);
            float dx = (float) Math.cos(a);
            float dz = (float) Math.sin(a);
            for (float t = 0; t < 24; t += 0.25f) {
                int x = (int) Math.floor(pos.x + dx * t);
                int z = (int) Math.floor(pos.z + dz * t);
                if (x < 0 || z < 0 || x >= W || z >= H) {
                    break;
                }
                if (LevelMap.isSolid(level.map().wallCell(x, z))) {
                    if (known[z * W + x] == 0) {
                        known[z * W + x] = 1;
                        dirty = true;
                    }
                    break;
                }
            }
        }
    }

    void update(Vector3f pos, Vector3f dir, float tpf) {
        if (level == null) {
            return;
        }
        sightT -= tpf;
        if (sightT <= 0) {
            sightT = 0.2f;
            see(pos, dir);
        }
        if (!visible) {
            return;
        }
        if (dirty) {
            refresh();
        }
        // fenetre : zoom x 8 colonnes, rows lignes, centree sur le joueur, bornee au plan
        int cols = Math.min(W, zoom * 8);
        int lines = Math.min(H, rows);
        int px = (int) Math.floor(pos.x);
        int pz = (int) Math.floor(pos.z);
        int x0 = Math.max(0, Math.min(W - cols, px - cols / 2));
        int z0 = Math.max(0, Math.min(H - lines, pz - lines / 2));
        // la texture couvre tout le plan : on decale ses coordonnees sur la fenetre
        float u0 = x0 / (float) W;
        float u1 = (x0 + cols) / (float) W;
        float v1 = 1f - z0 / (float) H;
        float v0 = 1f - (z0 + lines) / (float) H;
        int window = Objects.hash(cols, lines, x0, z0);
        if (window != shownWindow) {                       // meme fenetre : rien a renvoyer au GPU
            shownWindow = window;
            ((Quad) quad.getMesh()).updateGeometry(cols * scale, lines * scale);
            quad.getMesh().setBuffer(fr.eloane.gs.engine.scene.VertexBuffer.Type.TexCoord, 2,
                    new float[]{u0, v0, u1, v0, u1, v1, u0, v1});
        }
        quad.setLocalTranslation(0, screenH - lines * scale, 0);
        // fleche du joueur : trois pixels selon le cap, huit directions
        int[][] shapes = {{1, 0, -1, 1, -1, -1}, {-1, 0, 0, -1, 1, 1}, {0, 1, 1, -1, -1, -1},
            {1, 0, 0, -1, -1, 1}, {-1, 0, 1, 1, 1, -1}, {1, 0, 0, 1, -1, -1}, {0, -1, 1, 1, -1, 1},
            {-1, 0, 0, 1, 1, -1}};
        int octant = Math.floorMod(Math.round((float) Math.atan2(dir.z, dir.x) / (float) (Math.PI / 4)), 8);
        int[] s = shapes[octant];
        float bx = (px - x0) * scale;
        float by = screenH - (pz - z0 + 1) * scale;
        marker[0].setLocalTranslation(bx, by, 1);
        marker[1].setLocalTranslation(bx + s[0] * scale, by - s[1] * scale, 1);
        marker[2].setLocalTranslation(bx + s[2] * scale, by - s[3] * scale, 1);
    }

    /** Texture du plan : cases connues = ligne lum de la table +0x30, autres transparentes. */
    private void refresh() {
        dirty = false;
        AlphaTables alpha = level.alpha();
        int table = level.map().mapTable();
        AlphaTables.Blend b = alpha.exists(table) ? alpha.fit(table, lum, level.palette()) : null;
        int pre = b == null ? 0x808080 : b.premultiplied();
        int a = b == null ? 128 : b.alpha();
        buf.clear();
        for (int z = H - 1; z >= 0; z--) {
            for (int x = 0; x < W; x++) {
                if (known[z * W + x] != 0) {
                    buf.put((byte) (pre >> 16)).put((byte) (pre >> 8)).put((byte) pre).put((byte) a);
                } else {
                    buf.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
                }
            }
        }
        buf.flip();
        texture.getImage().setData(buf);
    }
}
