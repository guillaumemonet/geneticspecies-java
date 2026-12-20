package fov.gs.engine.input;

import fov.gs.engine.input.event.JoyAxisEvent;
import fov.gs.engine.input.event.JoyButtonEvent;
import fov.gs.engine.input.event.KeyInputEvent;
import fov.gs.engine.input.event.MouseButtonEvent;
import fov.gs.engine.input.event.MouseMotionEvent;
import fov.gs.engine.input.event.TouchEvent;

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
