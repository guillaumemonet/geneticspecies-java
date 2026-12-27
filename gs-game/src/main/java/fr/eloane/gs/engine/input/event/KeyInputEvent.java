package fr.eloane.gs.engine.input.event;

/** Touche enfoncee ou relachee. */
public class KeyInputEvent extends InputEvent {

    private final int keyCode;
    private final char keyChar;
    private final boolean pressed;
    private final boolean repeating;

    public KeyInputEvent(int keyCode, char keyChar, boolean pressed, boolean repeating) {
        this.keyCode = keyCode;
        this.keyChar = keyChar;
        this.pressed = pressed;
        this.repeating = repeating;
    }

    public int getKeyCode() {
        return keyCode;
    }

    public char getKeyChar() {
        return keyChar;
    }

    public boolean isPressed() {
        return pressed;
    }

    public boolean isReleased() {
        return !pressed;
    }

    public boolean isRepeating() {
        return repeating;
    }
}
