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
 * <p>La musique (module The Player 6.1) n'est pas jouee.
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

    OutroPlayer(Outro outro, AssetManager assets, int screenW, int screenH, Runnable done) {
        this.done = done;
        List<Outro.Page> pages = outro.pages();
        for (int i = 0; i < pages.size(); i++) {
            if (i == pages.size() - 1) {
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
        next();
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
