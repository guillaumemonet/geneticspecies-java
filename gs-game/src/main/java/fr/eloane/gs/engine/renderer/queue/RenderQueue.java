package fr.eloane.gs.engine.renderer.queue;

/** Files de rendu, dans l'ordre du trace. */
public final class RenderQueue {

    public enum Bucket {
        /** Opaque, trace d'abord. */
        Opaque,
        /** Fond. */
        Sky,
        /** Melange alpha, trace du plus loin au plus pres apres les opaques. */
        Transparent,
        /** Comme Transparent, mais apres l'assombrissement de la scene (fumee, flammes). */
        Translucent,
        /** Interface, en pixels de l'ecran. */
        Gui,
        /** Celle du parent. */
        Inherit
    }

    public enum ShadowMode {
        Off, Cast, Receive, CastAndReceive, Inherit
    }

    private RenderQueue() {
    }
}
