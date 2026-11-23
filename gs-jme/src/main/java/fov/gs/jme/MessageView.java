package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import fov.gs.data.AlphaTables;
import fov.gs.data.HudFont;
import fov.gs.data.IndexedImage;
import fov.gs.data.Palette;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Messages a l'ecran comme le jeu ($50928) : police de l'interface (Winsiz, {@link HudFont}),
 * chaque ligne centree, le bloc centre verticalement, les lettres collees (largeur propre
 * de chaque glyphe, $56550), une ligne par hauteur de glyphe. Chaque pixel de lettre passe
 * par une table de LevelNN.Alpha, T[intensite][decor] : la table choisie par le script
 * (action 5, second parametre) donne la couleur. Le melange est rendu par son equivalent
 * lineaire ({@link AlphaTables#fit}), en alpha premultiplie.
 */
final class MessageView {

    private final HudFont font;
    private final AssetManager assets;
    private final Node node = new Node("message");
    private final float scale;
    private final int screenW;
    private final int screenH;
    private final Map<Long, Texture2D> textures = new HashMap<>();
    private AlphaTables alpha;
    private Palette palette;
    private String text = "";
    private int table = -1;
    private int visible = Integer.MAX_VALUE;

    MessageView(HudFont font, AssetManager assets, int screenW, int screenH) {
        this.font = font;
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        this.scale = screenH / 250f;
    }

    Node node() {
        return node;
    }

    /** Tables et palette du niveau (les couleurs changent d'un niveau a l'autre). */
    void setLevel(AlphaTables alpha, Palette palette) {
        this.alpha = alpha;
        this.palette = palette;
        textures.clear();
        String t = text;
        text = "";
        setText(t, table);
    }

    String getText() {
        return text;
    }

    void setText(String s, int colourTable) {
        setText(s, colourTable, Integer.MAX_VALUE);
    }

    /**
     * Texte dont seuls les {@code chars} premiers caracteres sont traces (fiches de la touche
     * Help, un caractere par tick, $4F938) ; la mise en page reste celle du texte complet.
     */
    void setText(String s, int colourTable, int chars) {
        if (s == null) {
            s = "";
        }
        if (s.equals(text) && colourTable == table && chars == visible) {
            return;
        }
        text = s;
        table = colourTable;
        visible = chars;
        int drawn = 0;
        node.detachAllChildren();
        if (s.isEmpty()) {
            return;
        }
        String[] lines = s.split("\n", -1);
        float lineH = font.glyph(0) == null ? 26 * scale : font.glyph(0).height() * scale;
        float y = (screenH + lines.length * lineH) / 2f;           // haut du bloc
        for (String line : lines) {
            y -= lineH;
            float x = (screenW - width(line)) / 2f;
            for (char c : line.toCharArray()) {
                if (drawn++ >= chars) {
                    return;
                }
                int g = HudFont.glyphOf(c);
                IndexedImage img = g < 0 ? null : font.glyph(g);
                if (img == null) {
                    x += 8 * scale;
                    continue;
                }
                Geometry q = new Geometry("lettre", new Quad(img.width() * scale, img.height() * scale));
                Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
                m.setTexture("ColorMap", textures.computeIfAbsent(((long) colourTable << 32) | g, k -> texture(img)));
                RenderState rs = m.getAdditionalRenderState();
                rs.setBlendMode(RenderState.BlendMode.PremultAlpha);
                rs.setDepthWrite(false);
                q.setMaterial(m);
                q.setQueueBucket(RenderQueue.Bucket.Gui);
                q.setLocalTranslation(x, y, 2);
                node.attachChild(q);
                x += font.width(g) * scale;
            }
        }
    }

    private float width(String line) {
        float w = 0;
        for (char c : line.toCharArray()) {
            int g = HudFont.glyphOf(c);
            w += (g < 0 ? 8 : font.width(g)) * scale;
        }
        return w;
    }

    /** Glyphe dont chaque intensite s devient la couleur prémultipliee de T[s]. */
    private Texture2D texture(IndexedImage img) {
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
