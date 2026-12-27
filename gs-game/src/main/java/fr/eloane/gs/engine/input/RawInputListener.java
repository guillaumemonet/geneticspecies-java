package fr.eloane.gs.engine.input;

import fr.eloane.gs.engine.input.event.JoyAxisEvent;
import fr.eloane.gs.engine.input.event.JoyButtonEvent;
import fr.eloane.gs.engine.input.event.KeyInputEvent;
import fr.eloane.gs.engine.input.event.MouseButtonEvent;
import fr.eloane.gs.engine.input.event.MouseMotionEvent;
import fr.eloane.gs.engine.input.event.TouchEvent;

/** Evenements bruts, recus avant les actions (qu'ils peuvent consommer). */
public interface RawInputListener {

    void beginInput();

    void endInput();

    void onJoyAxisEvent(JoyAxisEvent evt);

    void onJoyButtonEvent(JoyButtonEvent evt);

    void onMouseMotionEvent(MouseMotionEvent evt);

    void onMouseButtonEvent(MouseButtonEvent evt);

    void onKeyEvent(KeyInputEvent evt);

    void onTouchEvent(TouchEvent evt);
}
