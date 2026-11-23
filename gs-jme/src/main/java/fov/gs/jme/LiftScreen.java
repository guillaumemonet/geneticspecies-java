package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import fov.gs.data.StageFile;
import java.util.List;

/**
 * Ecran de choix d'ascenseur. Le jeu ($5BBF0) assombrit, sur la vue du terminal de la
 * cabine, le rectangle de chaque niveau de l'etape (entree n° de niveau du fichier StageNN :
 * x1, y1, x2, y2 sur un ecran de 320 de large) et fait pulser celui de la destination
 * choisie ($5BFAC). Ici le panneau est dessine seul, en haut de l'ecran : niveaux de
 * l'etape en sombre, destinations possibles eclairees avec leur numero (police d'origine),
 * destination choisie qui pulse.
 */
final class LiftScreen {

    private static final ColorRGBA SHADOW = new ColorRGBA(0f, 0f, 0f, 0.55f);
    private static final ColorRGBA OTHER = new ColorRGBA(0.25f, 0.25f, 0.3f, 0.75f);
    private static final ColorRGBA REACHABLE = new ColorRGBA(0.2f, 0.45f, 0.2f, 0.85f);
    private static final ColorRGBA CURRENT = new ColorRGBA(0.2f, 0.3f, 0.6f, 0.85f);

    private final AssetManager assets;
    private final Node node = new Node("ascenseur");
    private final int screenW;
    private final int screenH;
    private Geometry selected;
    private float t;

    LiftScreen(AssetManager assets, int screenW, int screenH) {
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        node.setLocalTranslation(0, 0, 3);
    }

    Node node() {
        return node;
    }

    void hide() {
        node.detachAllChildren();
        selected = null;
    }

    /** Dessine l'etape : {@code current} niveau ou l'on est, {@code choice} index dans {@code menu}. */
    void show(StageFile stage, int current, List<StageFile.Destination> menu, int choice, Hud hud) {
        hide();
        float scale = screenW * 0.8f / 320f;
        float ox = screenW * 0.1f;
        float oy = screenH - 20;                       // haut du panneau (y vers le bas dans le jeu)
        // fond du panneau
        int maxY = 0;
        for (int lv = 0; lv < 256; lv++) {
            int[] r = stage.levelRect(lv);
            if (r != null) {
                maxY = Math.max(maxY, r[3]);
            }
        }
        quad(ox - 6, oy - (maxY + 6) * scale, 320 * scale + 12, (maxY + 12) * scale, SHADOW);
        for (int lv = 0; lv < 256; lv++) {
            int[] r = stage.levelRect(lv);
            if (r == null) {
                continue;
            }
            ColorRGBA c = lv == current ? CURRENT : OTHER;
            for (StageFile.Destination d : menu) {
                if (d.level() == lv) {
                    c = REACHABLE;
                }
            }
            boolean chosen = menu.get(choice).level() == lv;
            float x = ox + r[0] * scale;
            float w = Math.max(2, (r[2] - r[0]) * scale);
            float h = Math.max(2, (r[3] - r[1]) * scale);
            float y = oy - r[3] * scale;
            Geometry g = quad(x, y, w, h, chosen ? ColorRGBA.Yellow.clone() : c);
            if (chosen) {
                selected = g;
            }
            if (hud != null && lv != StageFile.END) {
                hud.label(node, String.format(java.util.Locale.ROOT, "%02x", lv), x + 2, y + 2, h - 4);
            }
        }
    }

    /** Pulsation de la destination choisie. */
    void update(float tpf) {
        if (selected == null) {
            return;
        }
        t += tpf;
        float a = 0.45f + 0.4f * (float) Math.abs(Math.sin(t * 4));
        selected.getMaterial().setColor("Color", new ColorRGBA(1f, 0.85f, 0.2f, a));
    }

    private Geometry quad(float x, float y, float w, float h, ColorRGBA color) {
        Geometry q = new Geometry("case", new Quad(w, h));
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", color);
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        q.setMaterial(m);
        q.setQueueBucket(RenderQueue.Bucket.Gui);
        q.setLocalTranslation(x, y, 0);
        node.attachChild(q);
        return q;
    }
}
