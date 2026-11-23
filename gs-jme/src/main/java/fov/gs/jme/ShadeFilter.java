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
import fov.gs.data.LevelMap;
import java.nio.ByteBuffer;

/**
 * Assombrissement a la distance du jeu d'origine, en post-traitement : pour chaque pixel,
 * la profondeur donne un niveau L de la table calculee comme le jeu
 * ({@link LevelMap#shadeLevels()}), et la couleur est multipliee par (1 - L/255), ce que
 * fait la table d'ombrage de LevelNN.Alpha (verifie : le blanc devient 255 - L).
 *
 * <p>Hypothese : l'index de la table du jeu est la distance en unites de position
 * (64 par case), comme les coordonnees du depart du joueur.
 */
final class ShadeFilter extends Filter {

    /** Resolution de la texture de correspondance (la table du jeu a 22272 entrees). */
    private static final int SAMPLES = 2048;

    private int[] levels;
    private Material material;
    private Texture2D table;
    private ByteBuffer buf;

    ShadeFilter(LevelMap map) {
        super("Assombrissement Genetic Species");
        this.levels = map.shadeLevels();
    }

    /** Distance, en cases, couverte par la table du jeu. */
    static float maxDistance() {
        return LevelMap.SHADE_STEPS / (float) LevelMap.CELL_UNITS;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        buf = BufferUtils.createByteBuffer(SAMPLES * 4);
        fill();
        table = new Texture2D(new Image(Image.Format.RGBA8, SAMPLES, 1, buf, ColorSpace.Linear));
        table.setMagFilter(Texture.MagFilter.Bilinear);
        table.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        table.setWrap(Texture.WrapMode.EdgeClamp);
        material = new Material(manager, "fov/gs/jme/Shade.j3md");
        material.setTexture("ShadeTable", table);
        material.setFloat("MaxDistance", maxDistance());
        material.setVector2("FrustumNearFar", new Vector2f(vp.getCamera().getFrustumNear(),
                vp.getCamera().getFrustumFar()));
    }

    private void fill() {
        buf.clear();
        for (int i = 0; i < SAMPLES; i++) {
            int src = Math.min(levels.length - 1, (int) ((long) i * levels.length / SAMPLES));
            byte l = (byte) levels[src];
            buf.put(l).put(l).put(l).put((byte) 0xFF);
        }
        buf.flip();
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
