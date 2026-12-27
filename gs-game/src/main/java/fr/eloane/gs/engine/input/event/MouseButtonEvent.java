package fr.eloane.gs.engine.input.event;

/** Bouton de la souris. */
public class MouseButtonEvent extends InputEvent {

    private final int button;
    private final boolean pressed;

    public MouseButtonEvent(int button, boolean pressed) {
        this.button = button;
        this.pressed = pressed;
    }

    public int getButtonIndex() {
        return button;
    }

    public boolean isPressed() {
        return pressed;
    }

    public boolean isReleased() {
        return !pressed;
    }
}
