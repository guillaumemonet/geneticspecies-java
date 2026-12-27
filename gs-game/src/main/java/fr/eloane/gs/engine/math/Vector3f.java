package fr.eloane.gs.engine.math;

/** Vecteur 3D, aux conventions de jMonkeyEngine (ce que le moteur du jeu utilisait avant le kit). */
public final class Vector3f implements Cloneable {

    public static final Vector3f ZERO = new Vector3f(0, 0, 0);
    public static final Vector3f UNIT_X = new Vector3f(1, 0, 0);
    public static final Vector3f UNIT_Y = new Vector3f(0, 1, 0);
    public static final Vector3f UNIT_Z = new Vector3f(0, 0, 1);
    public static final Vector3f UNIT_XYZ = new Vector3f(1, 1, 1);

    public float x;
    public float y;
    public float z;

    public Vector3f() {
    }

    public Vector3f(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public Vector3f(Vector3f v) {
        this(v.x, v.y, v.z);
    }

    public Vector3f set(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;
        return this;
    }

    public Vector3f set(Vector3f v) {
        return set(v.x, v.y, v.z);
    }

    public Vector3f add(Vector3f v) {
        return new Vector3f(x + v.x, y + v.y, z + v.z);
    }

    public Vector3f add(float ax, float ay, float az) {
        return new Vector3f(x + ax, y + ay, z + az);
    }

    public Vector3f addLocal(Vector3f v) {
        x += v.x;
        y += v.y;
        z += v.z;
        return this;
    }

    public Vector3f addLocal(float ax, float ay, float az) {
        x += ax;
        y += ay;
        z += az;
        return this;
    }

    public Vector3f subtract(Vector3f v) {
        return new Vector3f(x - v.x, y - v.y, z - v.z);
    }

    public Vector3f subtract(float sx, float sy, float sz) {
        return new Vector3f(x - sx, y - sy, z - sz);
    }

    public Vector3f subtractLocal(Vector3f v) {
        x -= v.x;
        y -= v.y;
        z -= v.z;
        return this;
    }

    public Vector3f subtractLocal(float sx, float sy, float sz) {
        x -= sx;
        y -= sy;
        z -= sz;
        return this;
    }

    public Vector3f mult(float s) {
        return new Vector3f(x * s, y * s, z * s);
    }

    public Vector3f mult(Vector3f v) {
        return new Vector3f(x * v.x, y * v.y, z * v.z);
    }

    public Vector3f multLocal(float s) {
        x *= s;
        y *= s;
        z *= s;
        return this;
    }

    public Vector3f multLocal(Vector3f v) {
        x *= v.x;
        y *= v.y;
        z *= v.z;
        return this;
    }

    public Vector3f multLocal(float sx, float sy, float sz) {
        x *= sx;
        y *= sy;
        z *= sz;
        return this;
    }

    public Vector3f divide(float s) {
        return mult(1f / s);
    }

    public Vector3f divideLocal(float s) {
        return multLocal(1f / s);
    }

    public Vector3f negate() {
        return new Vector3f(-x, -y, -z);
    }

    public Vector3f negateLocal() {
        x = -x;
        y = -y;
        z = -z;
        return this;
    }

    public float dot(Vector3f v) {
        return x * v.x + y * v.y + z * v.z;
    }

    public Vector3f cross(Vector3f v) {
        return new Vector3f(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
    }

    public Vector3f crossLocal(Vector3f v) {
        return set(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x);
    }

    public float lengthSquared() {
        return x * x + y * y + z * z;
    }

    public float length() {
        return (float) Math.sqrt(lengthSquared());
    }

    public float distanceSquared(Vector3f v) {
        float dx = x - v.x;
        float dy = y - v.y;
        float dz = z - v.z;
        return dx * dx + dy * dy + dz * dz;
    }

    public float distance(Vector3f v) {
        return (float) Math.sqrt(distanceSquared(v));
    }

    /** Vecteur unitaire ; le vecteur nul reste nul (comme jME). */
    public Vector3f normalize() {
        return clone().normalizeLocal();
    }

    public Vector3f normalizeLocal() {
        float l = lengthSquared();
        if (l != 1f && l != 0f) {
            float k = (float) (1.0 / Math.sqrt(l));
            x *= k;
            y *= k;
            z *= k;
        }
        return this;
    }

    public Vector3f zero() {
        return set(0, 0, 0);
    }

    public Vector3f interpolateLocal(Vector3f to, float t) {
        x = (1 - t) * x + t * to.x;
        y = (1 - t) * y + t * to.y;
        z = (1 - t) * z + t * to.z;
        return this;
    }

    public Vector3f interpolateLocal(Vector3f from, Vector3f to, float t) {
        return set(from).interpolateLocal(to, t);
    }

    public float angleBetween(Vector3f v) {
        return (float) Math.acos(Math.max(-1, Math.min(1, dot(v))));
    }

    public boolean isUnitVector() {
        return Math.abs(length() - 1f) < 0.01f;
    }

    public float getX() {
        return x;
    }

    public float getY() {
        return y;
    }

    public float getZ() {
        return z;
    }

    public Vector3f setX(float v) {
        x = v;
        return this;
    }

    public Vector3f setY(float v) {
        y = v;
        return this;
    }

    public Vector3f setZ(float v) {
        z = v;
        return this;
    }

    public float get(int i) {
        return i == 0 ? x : i == 1 ? y : z;
    }

    @Override
    public Vector3f clone() {
        return new Vector3f(x, y, z);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Vector3f v && Float.compare(x, v.x) == 0 && Float.compare(y, v.y) == 0
                && Float.compare(z, v.z) == 0;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(x) * 961 + Float.hashCode(y) * 31 + Float.hashCode(z);
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ", " + z + ")";
    }
}
