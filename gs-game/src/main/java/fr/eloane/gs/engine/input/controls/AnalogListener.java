package fr.eloane.gs.engine.input.controls;

/** Action tenue : {@code value} vaut le temps tenu (touches) ou le deplacement (axes). */
@FunctionalInterface
public interface AnalogListener extends InputListener {

    void onAnalog(String name, float value, float tpf);
}
