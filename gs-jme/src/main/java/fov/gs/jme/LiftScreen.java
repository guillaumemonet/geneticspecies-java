package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import fov.gs.data.Level;
import fov.gs.data.StageFile;

/**
 * Ecran d'ascenseur, comme le jeu ($5BBF0) : la vue passe par la table +0x34 de l'en-tete
 * (ligne 0x85 de sa version 24 bits, $5BDD8 ; ligne 0x60 en 256 couleurs, $5BD56) sur le rectangle de chaque niveau de l'etape (entree n° de niveau du fichier StageNN,
 * $5BD38) et sur les cages qui les relient (entrees 0x100 et suivantes : x, y1, y2, $5BE20),
 * ce qui dessine le plan de la station ; le niveau choisi passe par une ligne qui
 * oscille de 0x61 a 0xDF ($5BFAC). Coordonnees sur un ecran de 320 de large, mises a la largeur de la vue.
 */
final class LiftScreen {

    /** Ligne appliquee aux rectangles et aux cages : 24 bits ($5BDD8, $5BEB8), 256 couleurs. */
    private static final int ROW_TRUE = 0x85;
    private static final int ROW_INDEXED = 0x60;
    /** Largeur d'une cage : ($5694C >> 2) + 1 ($5BEC0), $5694C = largeur du curseur - 1. */
    private static final int SHAFT = 4;

    private final AssetManager assets;
    private final Node node = new Node("ascenseur");
    private final int screenW;
    private final int screenH;
    private Geometry selected;
    private float t;
    /** Equivalent premultiplie de la ligne des rectangles. */
    private ColorRGBA tint = new ColorRGBA(0, 0, 0, 0x60 / 255f);
    private Level level;
    private final ColorRGBA[] pulse = new ColorRGBA[64];

    /** Couleurs du niveau : table +0x34 de son en-tete. */
    void setLevel(Level lv) {
        if (lv == level) {
            return;
        }
        level = lv;
        java.util.Arrays.fill(pulse, null);
        if (lv.alpha().exists(lv.map().liftScreenTable())) {
            tint = row(lv.alpha().hasTrueColor() ? ROW_TRUE : ROW_INDEXED);
        }
    }

    /**
     * $56948 au tick {@code tick} : table de 64 mots $12F30 de l'executable, lue au tick & 63
     * ($533F8) ; c'est une sinusoide de 0x61 a 0xDF. Elle fait aussi pulser le curseur des menus.
     */
    static int pulseAt(int tick) {
        return (int) (160.5 + 63.5 * Math.sin(2 * Math.PI * ((tick & 63) + 0.5) / 64));
    }

    private ColorRGBA row(int r) {
        fov.gs.data.AlphaTables.Blend b = level.alpha().fit(level.map().liftScreenTable(), r, level.palette());
        int p = b.premultiplied();
        return new ColorRGBA((p >> 16 & 255) / 255f, (p >> 8 & 255) / 255f, (p & 255) / 255f, b.alpha() / 255f);
    }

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

    /** Plan de l'etape, niveau {@code chosen} (BCD) mis en evidence. */
    void show(StageFile stage, int chosen) {
        hide();
        float k = screenW / 320f;
        for (int lv = 0; lv < 256; lv++) {
            int[] r = stage.levelRect(lv);
            if (r == null) {
                continue;
            }
            Geometry g = rect(r[0] * k, r[1] * k, (r[2] - r[0] + 1) * k, (r[3] - r[1]) * k);
            if (lv == chosen) {
                selected = g;
                update(0);
            }
        }
        for (int[] s : stage.liftShafts()) {
            rect(s[0] * k, s[1] * k, SHAFT * k, (s[2] - s[1]) * k);
        }
    }

    /** Pulsation du niveau choisi. */
    void update(float tpf) {
        t += tpf;
        if (selected == null || level == null || !level.alpha().exists(level.map().liftScreenTable())) {
            return;
        }
        int i = (int) (t * 50) & 63;
        if (pulse[i] == null) {
            pulse[i] = row(pulseAt(i));
        }
        selected.getMaterial().setColor("Color", pulse[i]);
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
