package fov.gs.engine.scene.control;

import fov.gs.engine.renderer.RenderManager;
import fov.gs.engine.renderer.ViewPort;
import fov.gs.engine.scene.Spatial;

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
