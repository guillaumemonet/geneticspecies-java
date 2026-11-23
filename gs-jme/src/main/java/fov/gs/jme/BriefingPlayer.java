package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Texture2D;
import fov.gs.data.PictureViewer;
import java.util.ArrayList;
import java.util.List;

/**
 * Pages de briefing d'une etape ({@link PictureViewer}) comme les montre le jeu ($60D18) :
 * chaque page apparait en fondu, reste jusqu'a une touche, puis s'eteint ; la derniere
 * rend la main au jeu. Fond noir, page 320 x 256 centree au rapport 5:4.
 */
final class BriefingPlayer {

    private static final float FADE = 0.5f;

    private final List<Texture2D> pages = new ArrayList<>();
    private final Node node = new Node("briefing");
    private final Material material;
    private final Runnable done;
    private int page;
    private float t;
    /** 0 apparition, 1 attente, 2 extinction. */
    private int phase;

    BriefingPlayer(List<PictureViewer.Page> source, AssetManager assets, int screenW, int screenH, Runnable done) {
        this.done = done;
        for (PictureViewer.Page p : source) {
            pages.add(Textures.picture(p.image(), p.palette().toArray()));
        }
        Geometry back = new Geometry("fond", new Quad(screenW, screenH));
        Material black = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        black.setColor("Color", ColorRGBA.Black);
        back.setMaterial(black);
        node.attachChild(back);
        float h = screenH;
        float w = h * PictureViewer.WIDTH / (float) PictureViewer.HEIGHT * 1.0f;
        if (w > screenW) {
            w = screenW;
            h = w * PictureViewer.HEIGHT / PictureViewer.WIDTH;
        }
        Geometry screen = new Geometry("page", new Quad(w, h));
        screen.setLocalTranslation((screenW - w) / 2f, (screenH - h) / 2f, 1);
        material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", ColorRGBA.Black);
        screen.setMaterial(material);
        node.attachChild(screen);
        node.setLocalTranslation(0, 0, 5);          // au-dessus de l'interface et de l'arme
        show(0);
    }

    Node node() {
        return node;
    }

    boolean isEmpty() {
        return pages.isEmpty();
    }

    private void show(int i) {
        page = i;
        t = 0;
        phase = 0;
        if (i < pages.size()) {
            material.setTexture("ColorMap", pages.get(i));
        }
    }

    /** Touche du joueur : passer a l'extinction de la page. */
    void skip() {
        if (phase < 2) {
            phase = 2;
            t = 0;
        }
    }

    void update(float tpf) {
        if (page >= pages.size()) {
            return;
        }
        t += Math.min(tpf, 1f / 30f);
        float light;
        switch (phase) {
            case 0 -> {
                light = Math.min(1, t / FADE);
                if (t >= FADE) {
                    phase = 1;
                }
            }
            case 1 -> light = 1;
            default -> {
                light = Math.max(0, 1 - t / FADE);
                if (t >= FADE) {
                    show(page + 1);
                    if (page >= pages.size()) {
                        done.run();
                        return;
                    }
                }
            }
        }
        material.setColor("Color", new ColorRGBA(light, light, light, 1));
    }
}
