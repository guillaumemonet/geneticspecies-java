package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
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
import java.util.List;

/**
 * Ecran de mort, comme le jeu ($5046A a $50724) : la derniere image de la vue, en index de
 * palette, est retravaillee a chaque image par la table 15 de LevelNN.Alpha ($565A8), dont la
 * diagonale est remplacee par une table de l'executable ($50AC8 : le degrade rouge
 * s'eclaircit, les autres s'assombrissent). Chaque pixel est melange avec un voisin, a tour de
 * role lui-meme, celui de gauche, celui du dessus (deja traite : la vue coule vers le bas) et
 * celui du dessous : T[voisin][pixel]. Repete, le melange rougit et brouille la vue.
 *
 * <p>Mode 24 bits (celui par defaut) : la vue en index est tenue a jour de la meme facon, mais
 * l'ecran recoit la couleur de la paire (voisin, pixel) dans la table 24 bits associee a la
 * table 15 (RGB = T24[voisin][pixel], $565D0). Le texte n'est ecrit que dans la vue en index
 * ($506BE) : il apparait a l'ecran au melange suivant.
 *
 * <p>Apres 60 images, la page 35 des menus (« transmission terminated ») est ecrite au milieu
 * ($50928) par la table des menus (+0x3A) : une fenetre de 3 lettres avance d'une lettre
 * toutes les 6 images (compteur de 25 a 53 modulo le nombre de lettres), et les lettres deja
 * posees restent, prises dans le melange. Puis une pause de 41 + 60 images, et l'ecriture
 * reprend.
 */
final class DeathScreen {

    static final float TICK = 1f / 50f;
    /** Table de LevelNN.Alpha du melange ($565A8). */
    static final int TABLE = 15;
    private static final int TEXT_DELAY = 60;
    private static final int STEP = 6;
    private static final int WINDOW = 3;
    private static final int FIRST = 0x19;
    private static final int LAST = 0x35;
    private static final int PAUSE = -41;

    private final int w;
    private final int h;
    private final byte[] screen;
    private final byte[] copy;
    /** Couleurs affichees en mode 24 bits ; null : palette des index. */
    private final int[] rgb;
    private final AlphaTables alpha;
    private final byte[] blur;
    private final int textTable;
    private final Palette palette;
    private final HudFont font;
    private final List<String> lines;
    private final int chars;
    private final Node node = new Node("mort");
    private final Texture2D texture;
    private final ByteBuffer rgba;
    private int counter;
    private int position = FIRST;
    private float clock;
    private float shown;

    /**
     * @param blur table 15 de LevelNN.Alpha (65536 octets), diagonale deja remplacee ; null :
     *             pas de melange
     */
    DeathScreen(IndexedImage view, Palette palette, AlphaTables alpha, byte[] blur, int textTable,
            HudFont font, List<String> lines, AssetManager assets, int screenW, int screenH) {
        this.w = view.width();
        this.h = view.height();
        this.screen = view.pixels().clone();
        this.copy = new byte[screen.length];
        this.rgb = alpha != null && alpha.pairRgb(TABLE, 0, 0) >= 0 ? new int[screen.length] : null;
        if (rgb != null) {
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = palette.rgb(screen[i] & 0xFF);
            }
        }
        this.alpha = alpha;
        this.blur = blur;
        this.textTable = textTable;
        this.palette = palette;
        this.font = font;
        this.lines = lines;
        int n = 0;
        for (String l : lines) {
            n += l.length();
        }
        this.chars = Math.max(1, n);
        rgba = BufferUtils.createByteBuffer(w * h * 4);
        texture = new Texture2D(new Image(Image.Format.RGBA8, w, h, rgba, ColorSpace.sRGB));
        texture.setMagFilter(Texture.MagFilter.Nearest);
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        upload();
        Geometry q = new Geometry("mort", new Quad(screenW, screenH));
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", texture);
        q.setMaterial(m);
        q.setQueueBucket(RenderQueue.Bucket.Gui);
        q.setLocalTranslation(0, 0, 20f);                 // devant les messages et l'interface
        node.attachChild(q);
    }

    Node node() {
        return node;
    }

    /** Secondes depuis le debut de l'ecran. */
    float shown() {
        return shown;
    }

    void update(float tpf) {
        shown += tpf;
        clock = Math.min(clock + tpf, 0.2f);
        boolean changed = false;
        while (clock >= TICK) {
            clock -= TICK;
            tick();
            changed = true;
        }
        if (changed) {
            upload();
        }
    }

    private void tick() {
        counter++;
        System.arraycopy(screen, 0, copy, 0, screen.length);
        if (blur != null) {
            switch (counter & 3) {
                case 0 -> {                                       // lui-meme : la diagonale
                    blur[2] = 1;                                  // T[0][2] retouche a chaque tour ($50538)
                    for (int i = 0; i < screen.length; i++) {
                        mix(i, copy[i]);
                    }
                }
                case 1 -> {                                       // voisin de gauche
                    blur[2] = 1;
                    for (int i = 1; i < screen.length; i++) {
                        mix(i, copy[i - 1]);
                    }
                }
                case 2 -> {                                       // dessus, deja traite : coule
                    blur[2] = 1;
                    for (int i = w; i < screen.length; i++) {
                        mix(i, screen[i - w]);
                    }
                }
                default -> {                                      // dessous
                    blur[2] = 0x50;
                    for (int i = 0; i < screen.length - w; i++) {
                        mix(i, screen[i + w]);
                    }
                }
            }
        }
        if (counter >= TEXT_DELAY) {
            drawText(position % chars);
            if (counter % STEP == 0 && ++position == LAST) {
                position = FIRST;
                counter = PAUSE;
            }
        }
    }

    /** Pixel {@code i} melange avec le voisin {@code nbr} : index par la table 8 bits, couleur 24 bits. */
    private void mix(int i, byte nbr) {
        int hi = nbr & 0xFF;
        int lo = screen[i] & 0xFF;
        screen[i] = blur[hi << 8 | lo];
        if (rgb != null) {
            rgb[i] = alpha.pairRgb(TABLE, hi, lo);
        }
    }

    /** Fenetre de 3 lettres a partir de la lettre {@code skip}, centree comme $50928. */
    private void drawText(int skip) {
        if (font == null) {
            return;
        }
        IndexedImage g0 = font.glyph(0);
        int lh = g0 == null ? 26 : g0.height();
        int left = WINDOW;
        int k = 0;
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            int y = h / 2 - lines.size() * lh / 2;
            for (String line : lines) {
                int x = (w - width(line)) / 2;
                for (char c : line.toCharArray()) {
                    int g = HudFont.glyphOf(c);
                    boolean draw = pass == 0 ? k >= skip : true;
                    if (draw && left > 0) {
                        left--;
                        IndexedImage img = g < 0 ? null : font.glyph(g);
                        if (img != null) {
                            stamp(img, x, y);
                        }
                    }
                    x += g < 0 ? 8 : font.width(g);
                    k++;
                }
                y += lh;
            }
        }
    }

    private int width(String s) {
        int n = 0;
        for (char c : s.toCharArray()) {
            int g = HudFont.glyphOf(c);
            n += g < 0 ? 8 : font.width(g);
        }
        return n;
    }

    private void stamp(IndexedImage img, int x0, int y0) {
        boolean table = alpha != null && alpha.exists(textTable);
        for (int y = 0; y < img.height(); y++) {
            int sy = y0 + y;
            if (sy < 0 || sy >= h) {
                continue;
            }
            for (int x = 0; x < img.width(); x++) {
                int sx = x0 + x;
                int s = img.index(x, y);
                if (s == 0 || sx < 0 || sx >= w) {
                    continue;
                }
                int i = sy * w + sx;
                screen[i] = (byte) (table ? alpha.apply(textTable, s, screen[i] & 0xFF) : s);
            }
        }
    }

    private void upload() {
        rgba.clear();
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int c = rgb != null ? rgb[y * w + x] : palette.rgb(screen[y * w + x] & 0xFF);
                rgba.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 0xFF);
            }
        }
        rgba.flip();
        texture.getImage().setData(rgba);
    }

    /**
     * Image RGBA lue dans la carte graphique (lignes du bas vers le haut) ramenee a {@code w}
     * x {@code h} en index de la palette la plus proche.
     */
    static IndexedImage quantize(ByteBuffer src, int srcW, int srcH, int w, int h, Palette palette) {
        byte[] lut = new byte[1 << 15];
        int[] pal = palette.toArray();
        for (int k = 0; k < lut.length; k++) {
            int r = (k >> 10 & 31) << 3 | 4;
            int g = (k >> 5 & 31) << 3 | 4;
            int b = (k & 31) << 3 | 4;
            int best = 0;
            int bestD = Integer.MAX_VALUE;
            for (int p = 0; p < pal.length; p++) {
                int dr = (pal[p] >> 16 & 0xFF) - r;
                int dg = (pal[p] >> 8 & 0xFF) - g;
                int db = (pal[p] & 0xFF) - b;
                int d = dr * dr * 3 + dg * dg * 4 + db * db * 2;
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            lut[k] = (byte) best;
        }
        byte[] px = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int sy = srcH - 1 - (int) ((y + 0.5f) * srcH / h);
            for (int x = 0; x < w; x++) {
                int sx = (int) ((x + 0.5f) * srcW / w);
                int o = (sy * srcW + sx) * 4;
                int r = src.get(o) & 0xFF;
                int g = src.get(o + 1) & 0xFF;
                int b = src.get(o + 2) & 0xFF;
                px[y * w + x] = lut[(r >> 3) << 10 | (g >> 3) << 5 | b >> 3];
            }
        }
        return new IndexedImage(w, h, px);
    }
}
