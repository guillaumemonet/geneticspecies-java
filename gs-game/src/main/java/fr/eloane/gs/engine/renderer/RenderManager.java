package fr.eloane.gs.engine.renderer;

/** Passe aux controles pendant le trace (le rendu lui-meme est {@link GlRenderer}). */
public class RenderManager {

    private final GlRenderer renderer;

    public RenderManager(GlRenderer renderer) {
        this.renderer = renderer;
    }

    public GlRenderer getRenderer() {
        return renderer;
    }
}
