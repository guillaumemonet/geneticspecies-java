package fr.eloane.gs.engine.app;

import fr.eloane.gs.engine.input.InputManager;
import fr.eloane.gs.engine.input.KeyInput;
import fr.eloane.kit.display.Button;
import fr.eloane.kit.display.Pad;
import java.util.EnumMap;
import java.util.Map;

/**
 * Manettes et pad tactile du kit : chaque bouton joue une touche du clavier du jeu (fleches :
 * avancer, reculer, tourner ; tir ; ouvrir ; partir ; sonde ; menu ; plan) ; L et R changent
 * d'objet en main comme la molette.
 */
public class PadKeys implements SimpleApplication.InputSource {

    private static final Map<Button, Integer> KEYS = new EnumMap<>(Button.class);

    static {
        KEYS.put(Button.UP, KeyInput.KEY_UP);
        KEYS.put(Button.DOWN, KeyInput.KEY_DOWN);
        KEYS.put(Button.LEFT, KeyInput.KEY_LEFT);
        KEYS.put(Button.RIGHT, KeyInput.KEY_RIGHT);
        KEYS.put(Button.FIRE, KeyInput.KEY_LCONTROL);
        KEYS.put(Button.FIRE2, KeyInput.KEY_SPACE);
        KEYS.put(Button.X, KeyInput.KEY_RETURN);
        KEYS.put(Button.Y, KeyInput.KEY_DELETE);
        KEYS.put(Button.START, KeyInput.KEY_ESCAPE);
        KEYS.put(Button.SELECT, KeyInput.KEY_TAB);
    }

    @Override
    public void poll(InputManager in, Pad pad) {
        for (Map.Entry<Button, Integer> e : KEYS.entrySet()) {
            if (pad.pressed(e.getKey())) {
                in.keyEvent(e.getValue(), e.getKey() == Button.X ? '\r' : '\0', true);
            } else if (pad.released(e.getKey())) {
                in.keyEvent(e.getValue(), '\0', false);
            }
        }
        if (pad.pressed(Button.L)) {
            in.mouseMotionEvent(0, 0, 1);
        }
        if (pad.pressed(Button.R)) {
            in.mouseMotionEvent(0, 0, -1);
        }
    }
}
