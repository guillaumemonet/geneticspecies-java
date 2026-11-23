package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import fov.gs.data.HudFont;
import fov.gs.data.IndexedImage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interface en jeu dessinee avec la police d'origine (Winsiz, {@link HudFont}), disposee
 * comme sur les captures du manuel, aux bords de la fenetre (echelle : vue d'origine de
 * 250 lignes mise a la hauteur de la fenetre).
 */
final class Hud {

    private static final ColorRGBA WHITE = new ColorRGBA(0.9f, 0.9f, 0.9f, 0.85f);
    private static final ColorRGBA YELLOW = new ColorRGBA(1f, 0.82f, 0.15f, 0.9f);
    private static final ColorRGBA RED = new ColorRGBA(1f, 0.25f, 0.2f, 0.85f);
    private static final ColorRGBA DIM = new ColorRGBA(1f, 0.82f, 0.15f, 0.35f);

    private final HudFont font;
    private final AssetManager assets;
    private final Node node = new Node("interface");
    private final Map<Integer, Texture2D> textures = new HashMap<>();
    private final float scale;
    private final int screenW;
    private final int screenH;

    Hud(HudFont font, AssetManager assets, int screenW, int screenH) {
        this.font = font;
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        this.scale = screenH / 250f;
    }

    Node node() {
        return node;
    }

    /**
     * Redessine tout, comme sur les captures du manuel : munitions de l'arme en main en trois
     * chiffres en bas a gauche (rien si illimitees : -1), sante en barre verticale le long du
     * bord gauche, icones des objets portes en colonne sur le bord droit, en partant du bas
     * (l'objet en main en plein, les autres attenues).
     */
    void update(int health, int maxHealth, int ammo, List<Integer> items, int selected) {
        node.detachAllChildren();
        float margin = 3 * scale;
        if (ammo >= 0) {
            text(String.format(java.util.Locale.ROOT, "%03d", Math.min(ammo, 999)), margin + 4 * scale, margin, WHITE);
        }
        float top = screenH - 8 * scale;
        float h = Math.max(0, Math.min(1, health / (float) Math.max(1, maxHealth))) * (top - margin);
        bar(margin, margin, 2 * scale, h, health * 10 > maxHealth * 3 ? WHITE : RED);
        float right = screenW - margin;
        float y = margin;
        for (int i = 0; i < items.size(); i++) {
            int g = HudFont.iconOf(items.get(i));
            IndexedImage img = g < 0 ? null : font.glyph(g);
            if (img == null) {
                continue;
            }
            glyph(g, right - img.width() * scale, y, i == selected ? YELLOW : DIM);
            y += (img.height() + 3) * scale;
        }
    }

    private void bar(float x, float y, float w, float h, ColorRGBA color) {
        if (h <= 0) {
            return;
        }
        Geometry q = new Geometry("sante", new Quad(w, h));
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", color);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        q.setMaterial(m);
        q.setQueueBucket(RenderQueue.Bucket.Gui);
        q.setLocalTranslation(x, y, 0);
        node.attachChild(q);
    }

    /** Texte a la police d'origine dans {@code target}, a la hauteur {@code height} pixels. */
    void label(Node target, String s, float x, float y, float height) {
        float k = Math.max(4, height) / 26f;
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            IndexedImage img = g < 0 ? null : font.glyph(g);
            if (img == null) {
                x += 8 * k;
                continue;
            }
            Geometry q = new Geometry("lettre", new Quad(img.width() * k, img.height() * k));
            Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
            m.setTexture("ColorMap", textures.computeIfAbsent(g, key -> texture(img)));
            m.setColor("Color", WHITE);
            m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
            q.setMaterial(m);
            q.setQueueBucket(RenderQueue.Bucket.Gui);
            q.setLocalTranslation(x, y, 1);
            target.attachChild(q);
            x += (img.width() + 1) * k;
        }
    }

    private float textWidth(String s) {
        float w = 0;
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            w += (g < 0 ? 8 : font.width(g) + 1) * scale;
        }
        return w;
    }

    private void text(String s, float x, float y, ColorRGBA color) {
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            if (g < 0) {
                x += 8 * scale;
                continue;
            }
            glyph(g, x, y, color);
            x += (font.width(g) + 1) * scale;
        }
    }

    private void glyph(int g, float x, float y, ColorRGBA color) {
        IndexedImage img = font.glyph(g);
        if (img == null) {
            return;
        }
        Geometry q = new Geometry("glyphe" + g, new Quad(img.width() * scale, img.height() * scale));
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", textures.computeIfAbsent(g, k -> texture(img)));
        m.setColor("Color", color);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        q.setMaterial(m);
        q.setQueueBucket(RenderQueue.Bucket.Gui);
        q.setLocalTranslation(x, y, 0);
        node.attachChild(q);
    }

    /** Intensites du glyphe en blanc a opacite variable. */
    private static Texture2D texture(IndexedImage img) {
        int w = img.width();
        int h = img.height();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int a = Math.min(255, img.index(x, y) * 255 / HudFont.FULL);
                buf.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) a);
            }
        }
        buf.flip();
        Texture2D t = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf, ColorSpace.sRGB));
        t.setMagFilter(Texture.MagFilter.Nearest);
        t.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        return t;
    }
}
