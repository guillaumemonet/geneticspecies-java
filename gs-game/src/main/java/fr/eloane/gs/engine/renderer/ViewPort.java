package fr.eloane.gs.engine.renderer;

import fr.eloane.gs.engine.math.ColorRGBA;

/** Une vue : sa camera et sa couleur de fond. */
public class ViewPort {

    private final Camera camera;
    private final ColorRGBA background = new ColorRGBA(0, 0, 0, 1);

    public ViewPort(Camera camera) {
        this.camera = camera;
    }

    public Camera getCamera() {
        return camera;
    }

    public void setBackgroundColor(ColorRGBA c) {
        background.set(c);
    }

    public ColorRGBA getBackgroundColor() {
        return background;
    }
}
