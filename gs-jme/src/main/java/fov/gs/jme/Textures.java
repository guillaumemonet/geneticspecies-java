package fov.gs.jme;

import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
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

    /** Sprite : pixels non couverts transparents. */
    static Texture2D sprite(ObjectFrames.Frame frame, Palette pal) {
        return build(frame.image(), frame.opaque(), pal, Texture.WrapMode.EdgeClamp);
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
