package fr.eloane.gs.engine.scene.control;

import fr.eloane.gs.engine.renderer.RenderManager;
import fr.eloane.gs.engine.renderer.ViewPort;
import fr.eloane.gs.engine.scene.Spatial;

/** Comportement attache a un element de la scene. */
public interface Control {

    void setSpatial(Spatial spatial);

    /** Un pas du jeu. */
    void update(float tpf);

    /** Avant le trace de l'element. */
    void render(RenderManager rm, ViewPort vp);

    /** Copie pour un element clone. */
    Control cloneForSpatial(Spatial spatial);
}
