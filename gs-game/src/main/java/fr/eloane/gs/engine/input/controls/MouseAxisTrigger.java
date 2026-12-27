package fr.eloane.gs.engine.input.controls;

/** Un axe de la souris, dans un sens. */
public record MouseAxisTrigger(int mouseAxis, boolean negative) implements Trigger {

    public static int mouseAxisHash(int axis, boolean negative) {
        return (negative ? 768 : 512) | axis & 0xFF;
    }

    @Override
    public int triggerHashCode() {
        return mouseAxisHash(mouseAxis, negative);
    }
}
