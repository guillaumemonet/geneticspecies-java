package fr.eloane.gs.engine.input.controls;

/** Un bouton de la souris. */
public record MouseButtonTrigger(int mouseButton) implements Trigger {

    public static int mouseButtonHash(int button) {
        return 256 | button & 0xFF;
    }

    @Override
    public int triggerHashCode() {
        return mouseButtonHash(mouseButton);
    }
}
