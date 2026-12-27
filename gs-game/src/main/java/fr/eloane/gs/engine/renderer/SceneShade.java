package fr.eloane.gs.engine.renderer;

import fr.eloane.gs.engine.texture.Texture2D;

/**
 * Assombrissement a la distance, applique par les shaders a chaque surface du decor : un
 * facteur par canal lu dans {@code table} a la distance perpendiculaire / {@code maxDistance},
 * multiplie par 2 (un facteur peut depasser 1), puis le reglage de luminosite.
 */
public interface SceneShade {

    Texture2D table();

    float maxDistance();

    /** Reglage « brightness » des menus, -48 a +48. */
    float brightness();
}
