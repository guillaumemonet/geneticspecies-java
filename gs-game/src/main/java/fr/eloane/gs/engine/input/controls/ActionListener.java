package fr.eloane.gs.engine.input.controls;

/** Action enfoncee ou relachee. */
@FunctionalInterface
public interface ActionListener extends InputListener {

    void onAction(String name, boolean isPressed, float tpf);
}
