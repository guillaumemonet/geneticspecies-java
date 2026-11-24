package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Texture2D;
import fov.gs.data.HandWeapons;
import fov.gs.data.ObjectFrames;
import fov.gs.data.Palette;

/**
 * Arme tenue en main, dessinee par-dessus la vue comme dans le jeu : images de
 * {@link HandWeapons} (sprites compiles des fichiers Winsiz), a la palette du niveau, posees
 * en bas de l'ecran. La vue d'origine (320x250) est mise a la hauteur de la fenetre et
 * centree.
 *
 * <p>Au repos l'image 0 ; au tir les images 2 puis 3 (le rythme exact et l'alternance 0/1
 * restent a decoder). Balancement de la marche : {@link #setBob}.
 */
final class HandWeaponView {

    private static final float FIRE_FRAME_SECONDS = 0.09f;

    private final Node node = new Node("arme");
    private final Geometry geometry;
    private final Material material;
    private final HandWeapons hands;
    private final int screenW;
    private final int screenH;
    private final Texture2D[] textures = new Texture2D[HandWeapons.FRAMES];
    private final HandWeapons.Frame[] frames = new HandWeapons.Frame[HandWeapons.FRAMES];
    private float fireT = -1;
    private int shown;
    private int bobX;
    private int bobY;

    HandWeaponView(HandWeapons hands, AssetManager assets, int screenW, int screenH) {
        this.hands = hands;
        this.screenW = screenW;
        this.screenH = screenH;
        geometry = new Geometry("arme", new Quad(1, 1));
        material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        material.setFloat("AlphaDiscardThreshold", 0.5f);
        geometry.setMaterial(material);
        geometry.setQueueBucket(RenderQueue.Bucket.Gui);
        node.attachChild(geometry);
        node.setCullHint(Spatial.CullHint.Always);
    }

    Node node() {
        return node;
    }

    /** Arme de l'objet d'inventaire {@code item} (0-31), -1 ou sans image : mains vides. */
    void show(int item, Palette palette) {
        boolean any = false;
        for (int f = 0; f < HandWeapons.FRAMES; f++) {
            frames[f] = item < 0 ? null : hands.frame(item, f);
            textures[f] = frames[f] == null ? null
                    : Textures.sprite(new ObjectFrames.Frame(-1, frames[f].image(), frames[f].opaque(), 0), palette);
            any |= frames[f] != null;
        }
        fireT = -1;
        node.setCullHint(any ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        if (any) {
            display(0);
        }
    }

    /** Vrai si une arme est en main. */
    boolean armed() {
        return frames[0] != null;
    }

    void fire() {
        if (frames[2] != null) {
            fireT = 0;
        }
    }

    /** Balancement de la marche (voir {@link WalkBob}) : decalage de la table Winsiz. */
    void setBob(int state, int phase) {
        int[] o = hands.bobOffset(state, phase);
        if (o[0] != bobX || o[1] != bobY) {
            bobX = o[0];
            bobY = o[1];
            if (frames[0] != null) {
                display(shown);
            }
        }
    }

    void update(float tpf) {
        if (fireT < 0) {
            return;
        }
        fireT += Math.min(tpf, 1f / 30f);   // le premier tour, gonfle par le chargement, ne saute pas le tir
        int step = (int) (fireT / FIRE_FRAME_SECONDS);
        if (step >= 2) {
            fireT = -1;
            display(0);
        } else {
            display(frames[2 + step] != null ? 2 + step : 2);
        }
    }

    private void display(int f) {
        shown = f;
        HandWeapons.Frame fr = frames[f] != null ? frames[f] : frames[0];
        if (fr == null) {
            return;
        }
        material.setTexture("ColorMap", textures[f] != null ? textures[f] : textures[0]);
        float s = screenH / (float) hands.viewHeight();
        float w = fr.image().width() * s;
        float h = fr.image().height() * s;
        // le jeu dessine l'arme a partir du coin de la vue moins le mot de la table ($4FC30)
        float x = screenW / 2f + (fr.left() + bobX - hands.viewWidth() / 2f) * s;
        float y = (hands.viewHeight() - fr.top() - bobY - fr.image().height()) * s;
        geometry.setLocalScale(w, h, 1);
        geometry.setLocalTranslation(x, y, 0);
    }
}
