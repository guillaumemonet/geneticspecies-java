package fr.eloane.gs.engine.input;

import fr.eloane.gs.engine.input.controls.AnalogListener;
import fr.eloane.gs.engine.input.controls.KeyTrigger;
import fr.eloane.gs.engine.input.controls.MouseAxisTrigger;
import fr.eloane.gs.engine.math.Quaternion;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.Camera;

/**
 * Tourner la vue : souris (deplacement / 1024 x sensibilite, en radians, comme la camera
 * libre de jME) et touches {@link CameraInput#FLYCAM_LEFT} / {@link CameraInput#FLYCAM_RIGHT}
 * (1 radian par seconde). La vue reste horizontale : le jeu la redresse a chaque pas.
 */
public final class FlyByCamera implements AnalogListener {

    private final Camera cam;
    private final InputManager input;
    private boolean enabled = true;
    private float rotationSpeed = 1f;
    private boolean dragToRotate;

    public FlyByCamera(Camera cam, InputManager input) {
        this.cam = cam;
        this.input = input;
        input.addMapping(CameraInput.FLYCAM_LEFT, new KeyTrigger(KeyInput.KEY_LEFT),
                new MouseAxisTrigger(MouseInput.AXIS_X, true));
        input.addMapping(CameraInput.FLYCAM_RIGHT, new KeyTrigger(KeyInput.KEY_RIGHT),
                new MouseAxisTrigger(MouseInput.AXIS_X, false));
        input.addMapping(CameraInput.FLYCAM_UP, new KeyTrigger(KeyInput.KEY_UP),
                new MouseAxisTrigger(MouseInput.AXIS_Y, false));
        input.addMapping(CameraInput.FLYCAM_DOWN, new KeyTrigger(KeyInput.KEY_DOWN),
                new MouseAxisTrigger(MouseInput.AXIS_Y, true));
        input.addListener(this, CameraInput.FLYCAM_LEFT, CameraInput.FLYCAM_RIGHT, CameraInput.FLYCAM_UP,
                CameraInput.FLYCAM_DOWN);
    }

    public void setEnabled(boolean on) {
        enabled = on;
        input.setCursorVisible(!on || dragToRotate);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setRotationSpeed(float s) {
        rotationSpeed = s;
    }

    public float getRotationSpeed() {
        return rotationSpeed;
    }

    public void setDragToRotate(boolean on) {
        dragToRotate = on;
        input.setCursorVisible(on || !enabled);
    }

    public void setMoveSpeed(float s) {
    }

    @Override
    public void onAnalog(String name, float value, float tpf) {
        if (!enabled) {
            return;
        }
        // une touche tenue envoie la duree du pas (1 rad/s) ; la souris, pixels / 1024 x sensibilite
        float speed = isKeyHeld(name) ? 1f : rotationSpeed;
        switch (name) {
            case CameraInput.FLYCAM_LEFT -> rotate(value * speed, Vector3f.UNIT_Y);
            case CameraInput.FLYCAM_RIGHT -> rotate(-value * speed, Vector3f.UNIT_Y);
            case CameraInput.FLYCAM_UP -> rotate(-value * speed, cam.getLeft());
            case CameraInput.FLYCAM_DOWN -> rotate(value * speed, cam.getLeft());
            default -> {
            }
        }
    }

    /** Vrai si une touche liee a l'action est tenue (sinon c'est la souris). */
    private boolean isKeyHeld(String name) {
        return input.isActionKeyHeld(name);
    }

    private void rotate(float angle, Vector3f axis) {
        if (angle == 0) {
            return;
        }
        Quaternion q = new Quaternion().fromAngleAxis(angle, axis);
        cam.setRotation(q.multLocal(cam.getRotation()).normalizeLocal());
    }
}
