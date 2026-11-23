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

/**
 * Ecran d'ascenseur, comme le jeu ($5BBF0) : la vue est assombrie (table d'ombrage, niveau
 * 0x60) sur le rectangle de chaque niveau de l'etape (entree n° de niveau du fichier StageNN,
 * $5BD38) et sur les cages qui les relient (entrees 0x100 et suivantes : x, y1, y2, $5BE20),
 * ce qui dessine le plan de la station ; le niveau choisi n'est pas assombri mais pulse
 * ($5BFAC). Coordonnees sur un ecran de 320 de large, mises a la largeur de la vue.
 */
final class LiftScreen {

    /** Ligne de la table de l'ecran d'ascenseur appliquee aux rectangles ($5BDB0 : 0x6000). */
    static final int ROW = 0x60;
    /** Largeur d'une cage (non lue : choisie d'apres l'allure des captures). */
    private static final int SHAFT = 4;

    private final AssetManager assets;
    private final Node node = new Node("ascenseur");
    private final int screenW;
    private final int screenH;
    private Geometry selected;
    private float t;
    /** Equivalent premultiplie de T[0x60] de la table +0x34 de l'en-tete. */
    private ColorRGBA tint = new ColorRGBA(0, 0, 0, 0x60 / 255f);

    /** Couleurs du niveau : ligne 0x60 de la table +0x34 de LevelNN.Alpha. */
    void setBlend(fov.gs.data.AlphaTables.Blend b) {
        if (b == null) {
            return;
        }
        int p = b.premultiplied();
        tint = new ColorRGBA((p >> 16 & 255) / 255f, (p >> 8 & 255) / 255f, (p & 255) / 255f, b.alpha() / 255f);
    }

    LiftScreen(AssetManager assets, int screenW, int screenH) {
        this.assets = assets;
        this.screenW = screenW;
        this.screenH = screenH;
        node.setLocalTranslation(0, 0, 3);
        // la table remplace l'ancien assombrissement fixe : x (1 - 0x60/0xFF)
    }

    Node node() {
        return node;
    }

    void hide() {
        node.detachAllChildren();
        selected = null;
    }

    /** Plan de l'etape, niveau {@code chosen} (BCD) mis en evidence. */
    void show(StageFile stage, int chosen) {
        hide();
        float k = screenW / 320f;
        for (int lv = 0; lv < 256; lv++) {
            int[] r = stage.levelRect(lv);
            if (r == null) {
                continue;
            }
            Geometry g = rect(r[0] * k, r[1] * k, (r[2] - r[0]) * k, (r[3] - r[1]) * k);
            if (lv == chosen) {
                selected = g;
            }
        }
        for (int[] s : stage.liftShafts()) {
            rect(s[0] * k, s[1] * k, SHAFT * k, (s[2] - s[1]) * k);
        }
    }

    /** Pulsation du niveau choisi. */
    void update(float tpf) {
        if (selected == null) {
            return;
        }
        t += tpf;
        selected.getMaterial().setColor("Color", tint.mult((float) Math.abs(Math.sin(t * 4))));
    }

    /** Rectangle assombri, en coordonnees d'ecran du jeu (y vers le bas). */
    private Geometry rect(float x, float y, float w, float h) {
        Geometry q = new Geometry("ombre", new Quad(Math.max(1, w), Math.max(1, h)));
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", tint.clone());
        m.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.PremultAlpha);
        q.setMaterial(m);
        q.setQueueBucket(RenderQueue.Bucket.Gui);
        q.setLocalTranslation(x, screenH - y - h, 0);
        node.attachChild(q);
        return q;
    }
}
