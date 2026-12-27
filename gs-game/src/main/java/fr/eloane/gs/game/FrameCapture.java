package fr.eloane.gs.game;

import fr.eloane.gs.engine.renderer.GlRenderer;
import java.nio.ByteBuffer;

/**
 * Lit une fois, sur demande, l'image rendue par la vue (apres ses effets et avant
 * l'interface), en RGBA, lignes du bas vers le haut, a la taille de l'ecran virtuel.
 */
final class FrameCapture {

    private final GlRenderer renderer;
    private final int width;
    private final int height;
    private volatile ByteBuffer result;
    private volatile boolean pending;

    FrameCapture(GlRenderer renderer, int width, int height) {
        this.renderer = renderer;
        this.width = width;
        this.height = height;
    }

    void request() {
        result = null;
        pending = true;
        renderer.captureScene(width, height, b -> {
            result = b;
            pending = false;
        });
    }

    /** L'image lue, une seule fois ; null tant qu'elle n'est pas prete. */
    ByteBuffer take() {
        ByteBuffer r = result;
        result = null;
        return r;
    }

    /** Jamais : la lecture se fait a l'image suivante. */
    boolean failed() {
        return false;
    }
}
