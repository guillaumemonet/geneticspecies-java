package fr.eloane.gs.game;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.material.Material;
import fr.eloane.gs.engine.material.RenderState;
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
import fr.eloane.gs.data.HudFont;
import fr.eloane.gs.data.IndexedImage;
import fr.eloane.gs.data.Palette;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Texte a la police de l'interface, chaque pixel passe par une table de LevelNN.Alpha comme
 * le fait le jeu : T[intensite][ecran], rendu en alpha premultiplie. Partage par
 * les menus ; une texture par (table, glyphe).
 */
final class GlyphPainter {

    private final HudFont font;
    private final AssetManager assets;
    private final float scale;
    private final Map<Long, Texture2D> textures = new HashMap<>();
    private AlphaTables alpha;
    private Palette palette;

    GlyphPainter(HudFont font, AssetManager assets, int screenH) {
        this.font = font;
        this.assets = assets;
        this.scale = screenH / 250f;
    }

    void setLevel(AlphaTables alpha, Palette palette) {
        this.alpha = alpha;
        this.palette = palette;
        textures.clear();
    }

    /** Hauteur d'une ligne a l'ecran. */
    float lineHeight() {
        IndexedImage g = font.glyph(0);
        return (g == null ? 26 : g.height()) * scale;
    }

    float width(String s) {
        float w = 0;
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            w += (g < 0 ? 8 : font.width(g)) * scale;
        }
        return w;
    }

    /**
     * Table speciale : lettres ajoutees a l'ecran, chaque canal + intensite du glyphe, sature
     * (ecriture des menus en mode 24 bits).
     */
    static final int ADDITIVE = -1;

    /** Trace {@code s} dans {@code target}, coin bas gauche en (x, y), couleurs de la table. */
    void draw(Node target, String s, float x, float y, int table, float z) {
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            IndexedImage img = g < 0 ? null : font.glyph(g);
            if (img == null) {
                x += 8 * scale;
                continue;
            }
            Geometry q = new Geometry("lettre", new Quad(img.width() * scale, img.height() * scale));
            Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            m.setTexture("ColorMap", textures.computeIfAbsent(((long) table << 32) | g, k -> texture(img, table)));
            RenderState rs = m.getAdditionalRenderState();
            rs.setBlendMode(table == ADDITIVE ? RenderState.BlendMode.Additive : RenderState.BlendMode.PremultAlpha);
            rs.setDepthWrite(false);
            q.setMaterial(m);
            q.setQueueBucket(RenderQueue.Bucket.Gui);
            q.setLocalTranslation(x, y, z);
            target.attachChild(q);
            x += font.width(g) * scale;
        }
    }

    private Texture2D texture(IndexedImage img, int table) {
        int w = img.width();
        int h = img.height();
        Map<Integer, AlphaTables.Blend> fits = new HashMap<>();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int s = img.index(x, y);
                if (s == 0) {
                    buf.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
                    continue;
                }
                if (table == ADDITIVE) {
                    buf.put((byte) s).put((byte) s).put((byte) s).put((byte) 0xFF);
                    continue;
                }
                if (alpha == null || !alpha.exists(table)) {
                    int a = Math.min(255, s * 255 / HudFont.FULL);
                    buf.put((byte) a).put((byte) a).put((byte) a).put((byte) a);
                    continue;
                }
                AlphaTables.Blend b = fits.computeIfAbsent(s, k -> alpha.fit(table, k, palette));
                int p = b.premultiplied();
                buf.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) b.alpha());
            }
        }
        buf.flip();
        Texture2D t = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf, ColorSpace.sRGB));
        t.setMagFilter(Texture.MagFilter.Nearest);
        t.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        return t;
    }
}
