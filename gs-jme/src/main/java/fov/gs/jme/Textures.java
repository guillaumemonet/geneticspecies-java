package fov.gs.jme;

import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import fov.gs.data.AlphaTables;
import fov.gs.data.IndexedImage;
import fov.gs.data.ObjectFrames;
import fov.gs.data.Palette;
import java.nio.ByteBuffer;

/** Conversion en memoire des images 8 bits du jeu en textures jME (RGBA8). */
final class Textures {

    private Textures() {
    }

    /** Texture opaque (murs, sols), repetable. */
    static Texture2D opaque(IndexedImage img, Palette pal) {
        return build(img, null, pal, Texture.WrapMode.Repeat);
    }

    /** Image plein ecran (sequence de fin) avec sa palette RGB, filtrage lineaire. */
    static Texture2D picture(IndexedImage img, int[] rgb) {
        int w = img.width();
        int h = img.height();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int c = rgb[img.index(x, y) % rgb.length];
                buf.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 0xFF);
            }
        }
        buf.flip();
        Texture2D tex = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf, ColorSpace.sRGB));
        tex.setWrap(Texture.WrapMode.EdgeClamp);
        tex.setMagFilter(Texture.MagFilter.Bilinear);
        tex.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        return tex;
    }

    /** Sprite : pixels non couverts transparents. */
    static Texture2D sprite(ObjectFrames.Frame frame, Palette pal) {
        return build(frame.image(), frame.opaque(), pal, Texture.WrapMode.EdgeClamp);
    }

    /**
     * Sprite translucide : chaque index est remplace par la couleur et l'opacite qui
     * imitent le mieux la ligne correspondante de la table de melange du jeu, de sorte
     * qu'un melange alpha ordinaire du GPU reproduise la table (halos blancs, explosions).
     */
    static Texture2D blended(ObjectFrames.Frame frame, Palette pal, AlphaTables tables, int entry) {
        IndexedImage img = frame.image();
        boolean[] opaque = frame.opaque();
        AlphaTables.Blend[] cache = new AlphaTables.Blend[256];
        int w = img.width();
        int h = img.height();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int s = img.index(x, y);
                if (!opaque[y * w + x]) {
                    buf.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 0);
                    continue;
                }
                AlphaTables.Blend b = cache[s];
                if (b == null) {
                    b = tables.fit(entry, s, pal);
                    cache[s] = b;
                }
                int c = b.premultiplied();
                buf.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) b.alpha());
            }
        }
        buf.flip();
        Texture2D tex = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf, ColorSpace.sRGB));
        tex.setWrap(Texture.WrapMode.EdgeClamp);
        tex.setMagFilter(Texture.MagFilter.Nearest);
        tex.setMinFilter(Texture.MinFilter.Trilinear);
        return tex;
    }

    private static Texture2D build(IndexedImage img, boolean[] opaque, Palette pal, Texture.WrapMode wrap) {
        int w = img.width();
        int h = img.height();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        // jME / OpenGL : la premiere rangee du tampon est le bas de l'image
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int c = pal.rgb(img.index(x, y));
                boolean on = opaque == null || opaque[y * w + x];
                buf.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (on ? 0xFF : 0));
            }
        }
        buf.flip();
        Texture2D tex = new Texture2D(new Image(Image.Format.RGBA8, w, h, buf, ColorSpace.sRGB));
        tex.setWrap(wrap);
        // pixels nets de pres, mipmaps de loin
        tex.setMagFilter(Texture.MagFilter.Nearest);
        tex.setMinFilter(Texture.MinFilter.Trilinear);
        return tex;
    }
}
