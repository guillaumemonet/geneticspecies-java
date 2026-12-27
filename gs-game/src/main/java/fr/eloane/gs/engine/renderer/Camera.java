package fr.eloane.gs.engine.renderer;

import fr.eloane.gs.engine.math.Matrix4f;
import fr.eloane.gs.engine.math.Quaternion;
import fr.eloane.gs.engine.math.Vector3f;

/**
 * Camera aux conventions de jME : rotation identite = regard vers +Z, colonnes de la rotation
 * = gauche, haut, direction. Largeur et hauteur : la surface de l'interface, en pixels virtuels.
 */
public class Camera {

    private final Vector3f location = new Vector3f();
    private final Quaternion rotation = new Quaternion();
    private int width;
    private int height;
    private float fovY = 45f;
    private float aspect = 1f;
    private float near = 1f;
    private float far = 1000f;

    public Camera(int width, int height) {
        this.width = width;
        this.height = height;
        aspect = (float) width / height;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void resize(int w, int h, boolean fixAspect) {
        width = w;
        height = h;
        if (fixAspect) {
            aspect = (float) w / h;
        }
    }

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

    public Vector3f getDirection() {
        return rotation.getRotationColumn(2);
    }

    public Vector3f getLeft() {
        return rotation.getRotationColumn(0);
    }

    public Vector3f getUp() {
        return rotation.getRotationColumn(1);
    }

    public void lookAtDirection(Vector3f direction, Vector3f up) {
        rotation.lookAt(direction, up);
    }

    public void lookAt(Vector3f position, Vector3f up) {
        lookAtDirection(position.subtract(location), up);
    }

    public void setFrustumPerspective(float fovY, float aspect, float near, float far) {
        this.fovY = fovY;
        this.aspect = aspect;
        this.near = near;
        this.far = far;
    }

    public float getFovY() {
        return fovY;
    }

    public float getAspect() {
        return aspect;
    }

    public void setAspect(float a) {
        aspect = a;
    }

    public float getFrustumNear() {
        return near;
    }

    public float getFrustumFar() {
        return far;
    }

    public Matrix4f getViewMatrix() {
        return new Matrix4f().fromFrame(location, getDirection(), getUp());
    }

    public Matrix4f getProjectionMatrix() {
        return new Matrix4f().perspective(fovY, aspect, near, far);
    }

    public Matrix4f getViewProjectionMatrix() {
        return new Matrix4f().mult(getProjectionMatrix(), getViewMatrix());
    }

    /** Position a l'ecran (pixels, origine en bas a gauche) et profondeur 0-1 d'un point. */
    public Vector3f getScreenCoordinates(Vector3f world) {
        float[] c = getViewProjectionMatrix().transform(world.x, world.y, world.z);
        float w = c[3];
        return new Vector3f((c[0] / w + 1) / 2 * width, (c[1] / w + 1) / 2 * height, (c[2] / w + 1) / 2);
    }

    @Override
    public Camera clone() {
        Camera c = new Camera(width, height);
        c.location.set(location);
        c.rotation.set(rotation);
        c.setFrustumPerspective(fovY, aspect, near, far);
        return c;
    }
}
