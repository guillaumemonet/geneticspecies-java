package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.List;

/**
 * Sprites de la table 15 de LevelNN.Alpha en mode 24 bits ($5D8DA) : le jeu ignore leur
 * couleur et remplace chaque canal du decor par la moyenne du pixel et de son voisin de
 * droite. Effet de verre deforme : la creature 0xAC0 de plusieurs niveaux, le projectile de
 * l'arme 15, des objets du niveau 07.
 *
 * <p>Avec OpenGL : ces sprites portent le materiau {@code GlassMask.j3md} et vont dans la
 * file Translucent. Le filtre les retire de la file avant le rendu, puis, une fois la scene
 * rendue, trace leur forme dans un masque en la comparant a la profondeur de la scene ; sa
 * passe ({@code Glass.frag}) fait la moyenne la ou le masque est pose.
 */
final class GlassFilter extends Filter {

    /** Largeur de la vue du jeu : la moyenne se fait avec le pixel voisin a cette echelle. */
    private static final float VIEW_WIDTH = 320f;

    private Material material;
    private FrameBuffer maskBuffer;
    private Texture2D mask;
    private final List<Geometry> glass = new ArrayList<>();
    private RenderManager renderManager;
    private ViewPort viewPort;
    private final Vector2f invResolution = new Vector2f();

    GlassFilter() {
        super("Verre (table 15, 24 bits)");
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager rm, ViewPort vp, int w, int h) {
        renderManager = rm;
        viewPort = vp;
        mask = new Texture2D(w, h, Image.Format.RGBA8);
        mask.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        mask.setMagFilter(Texture.MagFilter.Nearest);
        maskBuffer = new FrameBuffer(w, h, 1);
        maskBuffer.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(mask));
        invResolution.set(1f / w, 1f / h);
        material = new Material(manager, "fov/gs/jme/Glass.j3md");
        material.setTexture("Mask", mask);
        material.setFloat("Step", 1f / VIEW_WIDTH);
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    /** Les sprites « verre » sont retires de la file : ils ne sont traces que dans le masque. */
    @Override
    protected void postQueue(RenderQueue queue) {
        glass.clear();
        // seuls les sprites « verre » : les autres (fumee, flammes) restent pour
        // le TranslucentBucketFilter
        GeometryList list = queue.getList(RenderQueue.Bucket.Translucent);
        List<Geometry> others = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Geometry g = list.get(i);
            String def = g.getMaterial().getMaterialDef().getAssetName();
            (def != null && def.endsWith("GlassMask.j3md") ? glass : others).add(g);
        }
        list.clear();
        for (Geometry g : others) {
            list.add(g);
        }
    }

    @Override
    protected void postFrame(RenderManager rm, ViewPort vp, FrameBuffer prevFilterBuffer, FrameBuffer sceneBuffer) {
        Renderer r = rm.getRenderer();
        r.setFrameBuffer(maskBuffer);
        r.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        r.clearBuffers(true, true, false);
        if (glass.isEmpty()) {
            return;
        }
        Texture depth = sceneBuffer == null || sceneBuffer.getDepthTarget() == null ? null
                : sceneBuffer.getDepthTarget().getTexture();
        if (depth == null) {
            return;
        }
        rm.setCamera(vp.getCamera(), false);
        for (Geometry g : glass) {
            Material m = g.getMaterial();
            m.setTexture("DepthTexture", depth);
            m.setVector2("InvResolution", invResolution);
            rm.renderGeometry(g);
        }
    }

    @Override
    protected void cleanUpFilter(Renderer r) {
        if (maskBuffer != null) {
            maskBuffer.dispose();
        }
    }
}
