package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import fov.gs.data.AlphaTables;
import fov.gs.data.LevelMap;
import fov.gs.data.Palette;
import java.nio.ByteBuffer;

/**
 * Assombrissement a la distance du jeu d'origine, en post-traitement : pour chaque pixel,
 * la profondeur donne un niveau L de la table calculee comme le jeu
 * ({@link LevelMap#shadeLevels()}), et la couleur passe par la ligne L de la table
 * d'ombrage de LevelNN.Alpha (entree +0x36 de l'en-tete, 4 partout : un gris qui va du
 * blanc a 255 - L). Un GPU ne sait pas appliquer une table d'index : chaque ligne est
 * remplacee par un facteur par canal, ajuste sur la palette (moindres carres). Les scripts
 * changent de table (action 7 : table 13 du niveau 02, eclairage rouge d'alerte).
 *
 * <p>Hypothese : l'index de la table du jeu est la distance en unites de position
 * (64 par case), comme les coordonnees du depart du joueur.
 */
final class ShadeFilter extends Filter {

    /** Resolution de la texture de correspondance (la table du jeu a 22272 entrees). */
    private static final int SAMPLES = 2048;

    private int[] levels;
    private final AlphaTables alpha;
    private final Palette palette;
    /** Facteurs R, G, B (x 128) de chaque ligne de la table active. */
    private final int[][] factors = new int[256][3];
    private int tableEntry = -1;
    private Material material;
    private Texture2D table;
    private ByteBuffer buf;

    ShadeFilter(LevelMap map, AlphaTables alpha, Palette palette) {
        super("Assombrissement Genetic Species");
        this.levels = map.shadeLevels();
        this.alpha = alpha;
        this.palette = palette;
        computeFactors(map.shadeTable());
        buf = BufferUtils.createByteBuffer(SAMPLES * 4);
        fill();
        table = new Texture2D(new Image(Image.Format.RGBA8, SAMPLES, 1, buf, ColorSpace.Linear));
        table.setMagFilter(Texture.MagFilter.Bilinear);
        table.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        table.setWrap(Texture.WrapMode.EdgeClamp);
    }

    /** Materiaux des sprites a table ({@code SpriteShade.j3md}) qui suivent cette table. */
    private final java.util.List<Material> sprites = new java.util.ArrayList<>();

    /** Fait assombrir {@code m} (SpriteShade.j3md) a sa distance par la table active. */
    void bind(Material m) {
        m.setTexture("ShadeTable", table);
        m.setFloat("MaxDistance", maxDistance());
        m.setFloat("Brightness", brightness);
        sprites.add(m);
    }

    /** Table d'ombrage de LevelNN.Alpha en usage ; vrai si elle a change. */
    boolean setTable(int entry) {
        if (entry == tableEntry || alpha == null || !alpha.exists(entry)) {
            return false;
        }
        computeFactors(entry);
        if (buf != null) {
            fill();
            table.getImage().setData(buf);
        }
        return true;
    }

    int table() {
        return tableEntry;
    }

    private void computeFactors(int entry) {
        tableEntry = entry;
        for (int l = 0; l < 256; l++) {
            for (int c = 0; c < 3; c++) {
                double num = 0;
                double den = 0;
                if (alpha != null && alpha.exists(entry)) {
                    for (int d = 0; d < 256; d++) {
                        int a = palette.rgb(d) >> (16 - 8 * c) & 0xFF;
                        int b = alpha.shadeRgb(entry, l, d, palette) >> (16 - 8 * c) & 0xFF;
                        num += a * b;
                        den += a * a;
                    }
                }
                double k = den > 0 ? num / den : 1 - l / 255.0;
                factors[l][c] = (int) Math.round(Math.max(0, Math.min(1.99, k)) * 128);
            }
        }
    }

    /** Distance, en cases, couverte par la table du jeu. */
    static float maxDistance() {
        return LevelMap.SHADE_STEPS / (float) LevelMap.CELL_UNITS;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        material = new Material(manager, "fov/gs/jme/Shade.j3md");
        material.setTexture("ShadeTable", table);
        material.setFloat("MaxDistance", maxDistance());
        material.setFloat("Brightness", brightness);
        material.setVector2("FrustumNearFar", new Vector2f(vp.getCamera().getFrustumNear(),
                vp.getCamera().getFrustumFar()));
    }

    private void fill() {
        buf.clear();
        for (int i = 0; i < SAMPLES; i++) {
            int src = Math.min(levels.length - 1, (int) ((long) i * levels.length / SAMPLES));
            int[] f = factors[levels[src] & 0xFF];
            buf.put((byte) f[0]).put((byte) f[1]).put((byte) f[2]).put((byte) 0xFF);
        }
        buf.flip();
    }

    private float brightness;

    /** Reglage « brightness » des menus (-48 a 48, 0 = default). */
    void setBrightness(float b) {
        brightness = b;
        if (material != null) {
            material.setFloat("Brightness", b);
        }
        for (Material m : sprites) {
            m.setFloat("Brightness", b);
        }
    }

    /** Nouvelle courbe (un script change l'eclairage du niveau, actions 25 et 26). */
    void setLevels(int[] newLevels) {
        levels = newLevels;
        if (buf != null) {
            fill();
            table.getImage().setData(buf);
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }
}
