package fr.eloane.gs.engine.input.controls;

/** Une touche du clavier ({@link fr.eloane.gs.engine.input.KeyInput}). */
public record KeyTrigger(int keyCode) implements Trigger {

    public int getKeyCode() {
        return keyCode;
    }

    public static int keyHash(int keyCode) {
        return keyCode & 0xFF;
    }

    @Override
    public int triggerHashCode() {
        return keyHash(keyCode);
    }
}
