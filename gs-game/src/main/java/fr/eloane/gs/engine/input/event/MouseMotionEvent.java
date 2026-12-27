package fr.eloane.gs.engine.input.event;

/** Deplacement de la souris, en pixels de l'ecran. */
public class MouseMotionEvent extends InputEvent {

    private final int dx;
    private final int dy;
    private final int dWheel;

    public MouseMotionEvent(int dx, int dy, int dWheel) {
        this.dx = dx;
        this.dy = dy;
        this.dWheel = dWheel;
    }

    public int getDX() {
        return dx;
    }

    public int getDY() {
        return dy;
    }

    public int getDeltaWheel() {
        return dWheel;
    }
}
