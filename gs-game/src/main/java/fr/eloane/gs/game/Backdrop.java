package fr.eloane.gs.game;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.material.Material;
import fr.eloane.gs.engine.material.RenderState;
import fr.eloane.gs.engine.math.ColorRGBA;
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
import fr.eloane.gs.data.IndexedImage;
import fr.eloane.gs.data.MenuBackdrop;
import fr.eloane.gs.data.Palette;
import java.nio.ByteBuffer;

/**
 * Fond des ecrans de menu : chaque pixel de la vue passe par la ligne s de la table
 * de LevelNN.Alpha designee par l'en-tete +0x32, s etant lu dans le motif de Winsiz (entree
 * 5). Rendu par l'equivalent en alpha premultiplie de chaque ligne ({@link AlphaTables#fit},
 * exact avec les tables 24 bits). Fondu d'ouverture et de fermeture : 5/256 par image a
 * 50 Hz, comme le jeu, rendu en attenuant le motif.
 */
final class Backdrop {

    private static final float FADE_PER_SECOND = 5f / 256f * 50f;

    private final MenuBackdrop pattern;
    private final AssetManager assets;
    private final Node node = new Node("fond des menus");
    private final int screenW;
    private final int screenH;
    private Geometry quad;
    private float k;
    private boolean shown;

    Backdrop(MenuBackdrop pattern, AssetManager assets, int screenW, int screenH) {
        this.pattern = pattern;
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        node.setLocalTranslation(0, 0, 1);
    }

    Node node() {
        return node;
    }

    /** Couleurs du niveau : table +0x32 de l'en-tete. */
    void setLevel(AlphaTables alpha, Palette palette, int table) {
        node.detachAllChildren();
        quad = null;
        if (pattern == null || alpha == null || !alpha.exists(table)) {
            return;
        }
        IndexedImage img = pattern.image();
        AlphaTables.Blend[] fits = new AlphaTables.Blend[256];
        ByteBuffer buf = BufferUtils.createByteBuffer(img.width() * img.height() * 4);
        for (int y = img.height() - 1; y >= 0; y--) {
            for (int x = 0; x < img.width(); x++) {
                int s = img.index(x, y);
                if (fits[s] == null) {
                    fits[s] = alpha.fit(table, s, palette);
                }
                int p = fits[s].premultiplied();
                buf.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) fits[s].alpha());
            }
        }
        buf.flip();
        Texture2D t = new Texture2D(new Image(Image.Format.RGBA8, img.width(), img.height(), buf, ColorSpace.sRGB));
        t.setMagFilter(Texture.MagFilter.Nearest);
        t.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", t);
        m.setColor("Color", new ColorRGBA(k, k, k, k));
        RenderState rs = m.getAdditionalRenderState();
        rs.setBlendMode(RenderState.BlendMode.PremultAlpha);
        rs.setDepthWrite(false);
        quad = new Geometry("fond", new Quad(screenW, screenH));
        quad.setMaterial(m);
        quad.setQueueBucket(RenderQueue.Bucket.Gui);
        node.attachChild(quad);
    }

    void show(boolean on) {
        shown = on;
    }

    boolean visible() {
        return k > 0;
    }

    void update(float tpf) {
        float target = shown ? 1f : 0f;
        if (k == target) {
            return;
        }
        k = shown ? Math.min(1f, k + FADE_PER_SECOND * tpf) : Math.max(0f, k - FADE_PER_SECOND * tpf);
        if (quad != null) {
            quad.getMaterial().setColor("Color", new ColorRGBA(k, k, k, k));
        }
    }
}
