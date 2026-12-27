package fr.eloane.gs.engine.audio;

import fr.eloane.gs.engine.math.Quaternion;
import fr.eloane.gs.engine.math.Vector3f;

/** L'oreille : suit la camera ; volume general. */
public final class Listener {

    private final Vector3f location = new Vector3f();
    private final Quaternion rotation = new Quaternion();
    private volatile float volume = 1f;

    public Vector3f getLocation() {
        return location;
    }

    public void setLocation(Vector3f v) {
        location.set(v);
    }

    public Quaternion getRotation() {
        return rotation;
    }

    public void setRotation(Quaternion q) {
        rotation.set(q);
    }

    public Vector3f getLeft() {
        return rotation.getRotationColumn(0);
    }

    public float getVolume() {
        return volume;
    }

    public void setVolume(float v) {
        volume = Math.max(0, v);
    }
}
