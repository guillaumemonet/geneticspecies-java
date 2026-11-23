package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Texture2D;
import fov.gs.data.Outro;
import java.util.ArrayList;
import java.util.List;

/**
 * Sequence de fin comme la joue {@code LevelFE.Map} : chaque page apparait en fondu depuis
 * le noir, reste affichee, puis s'eteint (durees du fichier, a 50 Hz) ; apres l'avant-derniere
 * page, le generique defile d'une ligne toutes les deux images (WaitTOF deux fois, $12272),
 * puis vient « GAME OVER ».
 *
 * <p>Les pages sont en haute resolution non entrelacee (640x256, pixels deux fois plus hauts
 * que larges) et le generique en haute resolution entrelacee (fenetre de 640x512 lignes) :
 * les deux occupent donc le meme cadre de rapport 640:512 a l'ecran.
 *
 * <p>La musique (module Tracker Packer 3 en fin de fichier) est jouee en continu par
 * {@link fov.gs.data.Tp3Player}, rendue a la volee dans un flux audio jME.
 */
final class OutroPlayer {

    /** Lignes du generique visibles a la fois (ecran entrelace de 0x202 lignes). */
    private static final int CREDITS_WINDOW = 512;
    /** Lignes par seconde : une ligne toutes les deux images a 50 Hz. */
    private static final float CREDITS_SPEED = Outro.TICKS_PER_SECOND / 2f;
    private static final float CREDITS_FADE = 1f;

    private record Step(Texture2D texture, float fadeIn, float hold, float fadeOut, boolean scroll) {
        float length() {
            return fadeIn + hold + fadeOut;
        }
    }

    private final List<Step> steps = new ArrayList<>();
    private final Node node = new Node("fin");
    private final Geometry screen;
    private final Material material;
    private final Runnable done;
    private int step = -1;
    private float t;
    private com.jme3.audio.AudioNode music;
    private static final int MUSIC_RATE = 44100;

    OutroPlayer(Outro outro, AssetManager assets, int screenW, int screenH, Runnable done) {
        this.done = done;
        List<Outro.Page> pages = outro.pages();
        for (int i = 0; i < pages.size(); i++) {
            if (i == pages.size() - 1 && outro.hasCredits()) {
                Texture2D credits = Textures.picture(outro.credits(), outro.creditsPalette());
                float scroll = (Outro.CREDITS_HEIGHT - CREDITS_WINDOW) / CREDITS_SPEED;
                steps.add(new Step(credits, CREDITS_FADE, scroll, CREDITS_FADE, true));
            }
            Outro.Page p = pages.get(i);
            steps.add(new Step(Textures.picture(p.image(), p.palette()), seconds(p.fadeIn()), seconds(p.hold()),
                    seconds(p.fadeOut()), false));
        }
        // cadre 640:512 centre, bandes noires autour
        float w = screenW;
        float h = w * 512f / 640f;
        if (h > screenH) {
            h = screenH;
            w = h * 640f / 512f;
        }
        screen = new Geometry("page", new Quad(w, h));
        screen.setLocalTranslation((screenW - w) / 2f, (screenH - h) / 2f, 1);
        material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", ColorRGBA.Black);
        screen.setMaterial(material);
        node.attachChild(screen);
        startMusic(outro);
        next();
    }

    /** Musique du module TP3, rendue par morceaux a la demande d'OpenAL. */
    private void startMusic(Outro outro) {
        try {
            fov.gs.data.Tp3Module module = fov.gs.data.Tp3Module.parse(outro.music());
            fov.gs.data.Tp3Player player = new fov.gs.data.Tp3Player(module, MUSIC_RATE);
            java.io.InputStream pcm = new java.io.InputStream() {
                private final short[] frames = new short[2 * 1024];
                private final byte[] bytes = new byte[frames.length * 2];
                private int at = bytes.length;

                @Override
                public int read() {
                    if (at >= bytes.length) {
                        fill();
                    }
                    return bytes[at++] & 0xFF;
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    int n = 0;
                    while (n < len) {
                        if (at >= bytes.length) {
                            fill();
                        }
                        int k = Math.min(len - n, bytes.length - at);
                        System.arraycopy(bytes, at, b, off + n, k);
                        at += k;
                        n += k;
                    }
                    return n;
                }

                private void fill() {
                    player.render(frames, frames.length / 2);
                    for (int i = 0; i < frames.length; i++) {
                        bytes[2 * i] = (byte) frames[i];            // OpenAL : petit-boutiste
                        bytes[2 * i + 1] = (byte) (frames[i] >> 8);
                    }
                    at = 0;
                }
            };
            com.jme3.audio.AudioStream stream = new com.jme3.audio.AudioStream();
            stream.setupFormat(2, 16, MUSIC_RATE);
            stream.updateData(pcm, -1);
            music = new com.jme3.audio.AudioNode(stream, new com.jme3.audio.AudioKey("LevelFE.Objects#musique", true));
            music.setPositional(false);
            music.setVolume(0.8f);
            node.attachChild(music);
            music.play();
            System.out.println("Musique de fin : \"" + module.title() + "\", " + module.length() + " positions");
        } catch (RuntimeException e) {
            System.err.println("Musique de fin illisible : " + e.getMessage());
        }
    }

    /** Arrete la musique (fin de la sequence). */
    void stop() {
        if (music != null) {
            music.stop();
            music = null;
        }
    }

    private static float seconds(int ticks) {
        return ticks / (float) Outro.TICKS_PER_SECOND;
    }

    Node node() {
        return node;
    }

    /** Passe a la page suivante (touche du joueur). */
    void skip() {
        next();
    }

    private void next() {
        step++;
        t = 0;
        if (step >= steps.size()) {
            stop();
            done.run();
            return;
        }
        material.setTexture("ColorMap", steps.get(step).texture());
        window(0);
    }

    /** Rangees [top, top + fenetre) du generique, ou toute la page. */
    private void window(float top) {
        Step s = steps.get(step);
        float v0 = 0;
        float v1 = 1;
        if (s.scroll()) {
            // texture retournee : v = 1 en haut de l'image
            v1 = 1 - top / Outro.CREDITS_HEIGHT;
            v0 = v1 - CREDITS_WINDOW / (float) Outro.CREDITS_HEIGHT;
        }
        VertexBuffer tc = screen.getMesh().getBuffer(VertexBuffer.Type.TexCoord);
        tc.updateData(com.jme3.util.BufferUtils.createFloatBuffer(0, v0, 1, v0, 1, v1, 0, v1));
    }

    void update(float tpf) {
        if (step >= steps.size()) {
            return;
        }
        t += tpf;
        Step s = steps.get(step);
        if (t >= s.length()) {
            next();
            return;
        }
        float light;
        if (t < s.fadeIn()) {
            light = t / s.fadeIn();
        } else if (t < s.fadeIn() + s.hold()) {
            light = 1;
        } else {
            light = s.fadeOut() <= 0 ? 0 : 1 - (t - s.fadeIn() - s.hold()) / s.fadeOut();
        }
        material.setColor("Color", new ColorRGBA(light, light, light, 1));
        if (s.scroll()) {
            float moving = Math.max(0, Math.min(s.hold(), t - s.fadeIn()));
            window(moving * CREDITS_SPEED);
        }
    }
}
