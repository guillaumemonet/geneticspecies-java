package fr.eloane.gs.engine.input;

import fr.eloane.gs.engine.input.controls.ActionListener;
import fr.eloane.gs.engine.input.controls.AnalogListener;
import fr.eloane.gs.engine.input.controls.InputListener;
import fr.eloane.gs.engine.input.controls.KeyTrigger;
import fr.eloane.gs.engine.input.controls.MouseAxisTrigger;
import fr.eloane.gs.engine.input.controls.MouseButtonTrigger;
import fr.eloane.gs.engine.input.controls.Trigger;
import fr.eloane.gs.engine.input.event.InputEvent;
import fr.eloane.gs.engine.input.event.KeyInputEvent;
import fr.eloane.gs.engine.input.event.MouseButtonEvent;
import fr.eloane.gs.engine.input.event.MouseMotionEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Actions nommees declenchees par des touches et la souris, comme l'InputManager de jME. La
 * plateforme ({@code fr.eloane.gs.desktop}, {@code fr.eloane.gs.android}) pousse les evenements ; ils sont
 * distribues au debut de chaque pas du jeu, sur son fil.
 */
public final class InputManager {

    private final Map<String, Set<Integer>> mappings = new LinkedHashMap<>();
    private final Map<Integer, List<String>> byTrigger = new HashMap<>();
    private final Map<String, List<InputListener>> listeners = new HashMap<>();
    private final List<RawInputListener> raw = new ArrayList<>();
    private final Set<Integer> held = new HashSet<>();
    private final ConcurrentLinkedQueue<InputEvent> queue = new ConcurrentLinkedQueue<>();
    private boolean cursorVisible = true;
    private Runnable onCursor = () -> { };
    private float mouseDx;
    private float mouseDy;

    // ------------------------------------------------------------------ actions

    public void addMapping(String name, Trigger... triggers) {
        Set<Integer> set = mappings.computeIfAbsent(name, n -> new java.util.LinkedHashSet<>());
        for (Trigger t : triggers) {
            if (set.add(t.triggerHashCode())) {
                byTrigger.computeIfAbsent(t.triggerHashCode(), k -> new ArrayList<>()).add(name);
            }
        }
    }

    public boolean hasMapping(String name) {
        return mappings.containsKey(name);
    }

    public void deleteMapping(String name) {
        Set<Integer> set = mappings.remove(name);
        if (set != null) {
            for (int h : set) {
                List<String> l = byTrigger.get(h);
                if (l != null) {
                    l.remove(name);
                }
            }
        }
    }

    public void deleteTrigger(String name, Trigger t) {
        Set<Integer> set = mappings.get(name);
        if (set != null && set.remove(t.triggerHashCode())) {
            List<String> l = byTrigger.get(t.triggerHashCode());
            if (l != null) {
                l.remove(name);
            }
        }
    }

    public void addListener(InputListener l, String... names) {
        for (String n : names) {
            List<InputListener> list = listeners.computeIfAbsent(n, k -> new ArrayList<>());
            if (!list.contains(l)) {
                list.add(l);
            }
        }
    }

    public void removeListener(InputListener l) {
        for (List<InputListener> list : listeners.values()) {
            list.remove(l);
        }
    }

    public void addRawInputListener(RawInputListener l) {
        raw.add(l);
    }

    public void removeRawInputListener(RawInputListener l) {
        raw.remove(l);
    }

    // ------------------------------------------------------------------ souris

    public boolean isCursorVisible() {
        return cursorVisible;
    }

    /** Pointeur visible : souris liberee ; cache : capturee pour tourner la vue. */
    public void setCursorVisible(boolean visible) {
        if (cursorVisible != visible) {
            cursorVisible = visible;
            onCursor.run();
        }
    }

    /** La plateforme capture ou libere la souris quand le jeu le demande. */
    public void onCursorChange(Runnable r) {
        onCursor = r;
    }

    /** Deplacement de la souris recu pendant ce pas (pixels), pour la camera libre. */
    public float takeMouseDx() {
        float d = mouseDx;
        mouseDx = 0;
        return d;
    }

    public float takeMouseDy() {
        float d = mouseDy;
        mouseDy = 0;
        return d;
    }

    // ------------------------------------------------------------------ evenements

    /** Depuis n'importe quel fil : une touche (code {@link KeyInput}). */
    public void keyEvent(int keyCode, char keyChar, boolean pressed) {
        queue.add(new KeyInputEvent(keyCode, keyChar, pressed, false));
    }

    public void mouseButtonEvent(int button, boolean pressed) {
        queue.add(new MouseButtonEvent(button, pressed));
    }

    public void mouseMotionEvent(int dx, int dy, int wheel) {
        if (dx != 0 || dy != 0 || wheel != 0) {
            queue.add(new MouseMotionEvent(dx, dy, wheel));
        }
    }

    /** Vrai si une touche liee a l'action est tenue en ce moment. */
    public boolean isActionKeyHeld(String name) {
        Set<Integer> set = mappings.get(name);
        if (set == null) {
            return false;
        }
        for (int h : set) {
            if (h < 256 && held.contains(h)) {
                return true;
            }
        }
        return false;
    }

    /** Vrai si le declencheur (touche, bouton) est tenu. */
    public boolean isHeld(Trigger t) {
        return held.contains(t.triggerHashCode());
    }

    /** Debut du pas : distribue les evenements recus, puis les actions tenues. */
    public void update(float tpf) {
        for (RawInputListener l : raw) {
            l.beginInput();
        }
        for (InputEvent e; (e = queue.poll()) != null; ) {
            dispatch(e, tpf);
        }
        for (RawInputListener l : raw) {
            l.endInput();
        }
        // actions tenues : valeur = duree de ce pas
        for (int h : new ArrayList<>(held)) {
            analog(h, tpf, tpf);
        }
    }

    private void dispatch(InputEvent e, float tpf) {
        if (e instanceof KeyInputEvent k) {
            for (RawInputListener l : new ArrayList<>(raw)) {
                l.onKeyEvent(k);
            }
            int h = KeyTrigger.keyHash(k.getKeyCode());
            press(h, k.isPressed(), k.isConsumed(), tpf);
        } else if (e instanceof MouseButtonEvent b) {
            for (RawInputListener l : new ArrayList<>(raw)) {
                l.onMouseButtonEvent(b);
            }
            press(MouseButtonTrigger.mouseButtonHash(b.getButtonIndex()), b.isPressed(), b.isConsumed(), tpf);
        } else if (e instanceof MouseMotionEvent m) {
            for (RawInputListener l : new ArrayList<>(raw)) {
                l.onMouseMotionEvent(m);
            }
            if (m.isConsumed()) {
                return;
            }
            mouseDx += m.getDX();
            mouseDy += m.getDY();
            if (m.getDX() != 0) {
                analog(MouseAxisTrigger.mouseAxisHash(MouseInput.AXIS_X, m.getDX() < 0), Math.abs(m.getDX()) / 1024f, tpf);
            }
            if (m.getDY() != 0) {
                analog(MouseAxisTrigger.mouseAxisHash(MouseInput.AXIS_Y, m.getDY() < 0), Math.abs(m.getDY()) / 1024f, tpf);
            }
            if (m.getDeltaWheel() != 0) {
                int h = MouseAxisTrigger.mouseAxisHash(MouseInput.AXIS_WHEEL, m.getDeltaWheel() < 0);
                // la molette se comporte comme une touche frappee
                action(h, true, tpf);
                action(h, false, tpf);
                analog(h, Math.abs(m.getDeltaWheel()), tpf);
            }
        }
    }

    private void press(int h, boolean pressed, boolean consumed, float tpf) {
        if (pressed) {
            if (consumed) {
                return;
            }
            held.add(h);
        } else if (!held.remove(h)) {
            return;                                    // enfoncee pendant que le menu l'avait prise
        }
        action(h, pressed, tpf);
    }

    private void action(int h, boolean pressed, float tpf) {
        List<String> names = byTrigger.get(h);
        if (names == null) {
            return;
        }
        for (String n : new ArrayList<>(names)) {
            for (InputListener l : new ArrayList<>(listeners.getOrDefault(n, List.of()))) {
                if (l instanceof ActionListener a) {
                    a.onAction(n, pressed, tpf);
                }
            }
        }
    }

    private void analog(int h, float value, float tpf) {
        List<String> names = byTrigger.get(h);
        if (names == null) {
            return;
        }
        for (String n : new ArrayList<>(names)) {
            for (InputListener l : new ArrayList<>(listeners.getOrDefault(n, List.of()))) {
                if (l instanceof AnalogListener a) {
                    a.onAnalog(n, value, tpf);
                }
            }
        }
    }

    /** Relache tout (perte du focus). */
    public void releaseAll() {
        for (int h : new ArrayList<>(held)) {
            if (h < 256) {
                queue.add(new KeyInputEvent(h, '\0', false, false));
            } else if (h < 512) {
                queue.add(new MouseButtonEvent(h & 0xFF, false));
            }
        }
    }
}
