package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioNode;
import com.jme3.audio.AudioStream;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import fov.gs.data.Cdxl;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * Lecture de l'animation CDXL en plein ecran : l'image suit le temps ecoule (une image par
 * paquet de son, ~6,2 images/s) et le son de chaque image est joue en flux a 11 025 Hz.
 * L'image d'origine (basse resolution, 275 x 140) est agrandie au rapport de l'ecran Amiga.
 */
final class CdxlPlayer {

    private final Cdxl anim;
    private final Node node = new Node("animation");
    private final Geometry screen;
    private final Material material;
    private final Runnable done;
    private Texture2D texture;
    private Image image;
    private ByteBuffer pixels;
    private AudioNode sound;
    private float t;
    private float fps = 6.2f;
    private int shown = -1;
    private boolean finished;

    CdxlPlayer(Cdxl anim, AssetManager assets, int screenW, int screenH, Runnable done) {
        this.anim = anim;
        this.done = done;
        Geometry back = new Geometry("fond", new Quad(screenW, screenH));
        Material black = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        black.setColor("Color", ColorRGBA.Black);
        back.setMaterial(black);
        node.attachChild(back);
        // basse resolution PAL : 320 x 256 a l'ecran 4:3 ; l'image de 275 x 140 y est centree
        float scale = screenH / 256f * 1.2f;          // un peu agrandie : l'image n'occupe pas tout l'ecran d'origine
        float w = 275 * scale;
        float h = 140 * scale;
        if (w > screenW) {
            h = h * screenW / w;
            w = screenW;
        }
        screen = new Geometry("image", new Quad(w, h));
        screen.setLocalTranslation((screenW - w) / 2f, (screenH - h) / 2f, 1);
        material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        screen.setMaterial(material);
        node.attachChild(screen);
        node.setLocalTranslation(0, 0, 5);
        startSound(assets);
    }

    Node node() {
        return node;
    }

    /** Son en flux : le son des images est lu au fur et a mesure, converti en non signe. */
    private void startSound(AssetManager assets) {
        InputStream pcm = new InputStream() {
            private int frame;
            private byte[] buf = new byte[0];
            private int at;

            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (at >= buf.length) {
                    if (finished || frame >= anim.frameCount()) {
                        return -1;
                    }
                    byte[] a = anim.frame(frame++).audio();
                    buf = new byte[a.length];
                    for (int i = 0; i < a.length; i++) {
                        buf[i] = (byte) (a[i] + 128);
                    }
                    at = 0;
                    if (buf.length == 0) {
                        return 0;
                    }
                }
                int n = Math.min(len, buf.length - at);
                System.arraycopy(buf, at, b, off, n);
                at += n;
                return n;
            }
        };
        try {
            AudioStream stream = new AudioStream();
            stream.setupFormat(1, 8, Cdxl.AUDIO_RATE);
            stream.updateData(pcm, -1);
            sound = new AudioNode(stream, new AudioKey("GS-Anim.Cdxl#son", true));
            sound.setPositional(false);
            node.attachChild(sound);
            sound.play();
        } catch (RuntimeException e) {
            System.err.println("Son de l'animation impossible : " + e.getMessage());
        }
    }

    void skip() {
        stop();
    }

    private void stop() {
        if (finished) {
            return;
        }
        finished = true;
        if (sound != null) {
            sound.stop();
        }
        done.run();
    }

    void update(float tpf) {
        if (finished) {
            return;
        }
        t += Math.min(tpf, 0.25f);
        int k = (int) (t * fps);
        if (k >= anim.frameCount()) {
            stop();
            return;
        }
        if (k == shown) {
            return;
        }
        try {
            Cdxl.Frame f = anim.frame(k);
            fps = anim.frameRate(f);
            show(f);
            shown = k;
        } catch (IOException e) {
            System.err.println("Animation illisible : " + e.getMessage());
            stop();
        }
    }

    private void show(Cdxl.Frame f) {
        int w = f.width();
        int h = f.height();
        if (texture == null || image.getWidth() != w || image.getHeight() != h) {
            pixels = BufferUtils.createByteBuffer(w * h * 4);
            image = new Image(Image.Format.RGBA8, w, h, pixels, ColorSpace.sRGB);
            texture = new Texture2D(image);
            texture.setMagFilter(Texture.MagFilter.Bilinear);
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
            material.setTexture("ColorMap", texture);
        }
        pixels.clear();
        int[] rgb = f.rgb();
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int c = rgb[y * w + x];
                pixels.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 0xFF);
            }
        }
        pixels.flip();
        image.setData(pixels);
    }
}
