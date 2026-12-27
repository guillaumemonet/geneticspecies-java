package fr.eloane.gs.engine.font;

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
import fr.eloane.kit.display.image.Painter;
import fr.eloane.kit.display.image.Picture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Texte de l'interface (mise au point) : comme jME, l'origine est en haut a gauche du texte et
 * les lignes descendent.
 */
public class BitmapText extends Node {

    private final BitmapFont font;
    private String text = "";
    private ColorRGBA color = new ColorRGBA(1, 1, 1, 1);
    private float size;
    private Geometry quad;
    private Material material;
    private int lines;
    private int columns;

    public BitmapText(BitmapFont font) {
        super("texte");
        this.font = font;
        this.size = font.getLineHeight();
        setQueueBucket(RenderQueue.Bucket.Gui);
    }

    public void setText(String t) {
        t = t == null ? "" : t;
        if (t.equals(text) && quad != null) {
            return;
        }
        text = t;
        rebuild();
    }

    public String getText() {
        return text;
    }

    public void setColor(ColorRGBA c) {
        color = c.clone();
        if (material != null) {
            material.setColor("Color", color);
        }
    }

    public void setSize(float s) {
        size = s;
        rebuild();
    }

    public float getLineHeight() {
        return size;
    }

    public float getLineWidth() {
        return columns * 4 * size / 7f;
    }

    public float getHeight() {
        return lines * size;
    }

    private void rebuild() {
        detachAllChildren();
        quad = null;
        String[] rows = text.split("\n", -1);
        lines = text.isEmpty() ? 0 : rows.length;
        columns = 0;
        for (String r : rows) {
            columns = Math.max(columns, r.length());
        }
        if (text.isBlank()) {
            return;
        }
        int w = columns * 4;
        int h = lines * 7;
        Picture pic = new Picture(w, h);
        Painter p = pic.createGraphics();
        p.setColor(0xFFFFFFFF);
        for (int i = 0; i < rows.length; i++) {
            p.drawString(rows[i], 0, i * 7 + 6);
        }
        ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = pic.getRGB(x, h - 1 - y);
                int i = (y * w + x) * 4;
                buf.put(i, (byte) (argb >> 16)).put(i + 1, (byte) (argb >> 8)).put(i + 2, (byte) argb)
                        .put(i + 3, (byte) (argb >>> 24));
            }
        }
        Texture2D tex = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf));
        tex.setMagFilter(Texture.MagFilter.Nearest);
        tex.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        float k = size / 7f;
        quad = new Geometry("texte", new Quad(w * k, h * k));
        material = new Material(null, Material.UNSHADED);
        material.setTexture("ColorMap", tex);
        material.setColor("Color", color);
        material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        quad.setMaterial(material);
        quad.setLocalTranslation(0, -h * k, 0);
        attachChild(quad);
    }
}
