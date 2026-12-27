package fr.eloane.gs.engine.math;

/** Rotation, aux formules de jMonkeyEngine (angles, axes, colonnes). */
public final class Quaternion implements Cloneable {

    public static final Quaternion IDENTITY = new Quaternion();

    float x;
    float y;
    float z;
    float w = 1;

    public Quaternion() {
    }

    public Quaternion(float x, float y, float z, float w) {
        set(x, y, z, w);
    }

    public Quaternion set(float x, float y, float z, float w) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.w = w;
        return this;
    }

    public Quaternion set(Quaternion q) {
        return set(q.x, q.y, q.z, q.w);
    }

    public Quaternion loadIdentity() {
        return set(0, 0, 0, 1);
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

    public float getW() {
        return w;
    }

    /** Angles en radians autour de X, Y et Z (ordre de jME : Z, puis X, puis Y). */
    public Quaternion fromAngles(float xAngle, float yAngle, float zAngle) {
        float angle = zAngle * 0.5f;
        float sinZ = (float) Math.sin(angle);
        float cosZ = (float) Math.cos(angle);
        angle = yAngle * 0.5f;
        float sinY = (float) Math.sin(angle);
        float cosY = (float) Math.cos(angle);
        angle = xAngle * 0.5f;
        float sinX = (float) Math.sin(angle);
        float cosX = (float) Math.cos(angle);
        float cosYXcosZ = cosY * cosZ;
        float sinYXsinZ = sinY * sinZ;
        float cosYXsinZ = cosY * sinZ;
        float sinYXcosZ = sinY * cosZ;
        w = cosYXcosZ * cosX - sinYXsinZ * sinX;
        x = cosYXcosZ * sinX + sinYXsinZ * cosX;
        y = sinYXcosZ * cosX + cosYXsinZ * sinX;
        z = cosYXsinZ * cosX - sinYXcosZ * sinX;
        return normalizeLocal();
    }

    public Quaternion fromAngles(float[] a) {
        return fromAngles(a[0], a[1], a[2]);
    }

    /** {x, y, z} en radians ; {@code angles} peut etre null. */
    public float[] toAngles(float[] angles) {
        if (angles == null) {
            angles = new float[3];
        }
        float sqw = w * w;
        float sqx = x * x;
        float sqy = y * y;
        float sqz = z * z;
        float unit = sqx + sqy + sqz + sqw;
        float test = x * y + z * w;
        if (test > 0.499f * unit) {
            angles[1] = 2 * (float) Math.atan2(x, w);
            angles[2] = FastMath.HALF_PI;
            angles[0] = 0;
        } else if (test < -0.499f * unit) {
            angles[1] = -2 * (float) Math.atan2(x, w);
            angles[2] = -FastMath.HALF_PI;
            angles[0] = 0;
        } else {
            angles[1] = (float) Math.atan2(2 * y * w - 2 * x * z, sqx - sqy - sqz + sqw);
            angles[2] = (float) Math.asin(2 * test / unit);
            angles[0] = (float) Math.atan2(2 * x * w - 2 * y * z, -sqx + sqy - sqz + sqw);
        }
        return angles;
    }

    public Quaternion fromAngleAxis(float angle, Vector3f axis) {
        Vector3f n = axis.normalize();
        float half = 0.5f * angle;
        float s = (float) Math.sin(half);
        return set(s * n.x, s * n.y, s * n.z, (float) Math.cos(half));
    }

    public Quaternion fromAngleNormalAxis(float angle, Vector3f axis) {
        float half = 0.5f * angle;
        float s = (float) Math.sin(half);
        return set(s * axis.x, s * axis.y, s * axis.z, (float) Math.cos(half));
    }

    /** Rotation dont les colonnes sont ces trois axes. */
    public Quaternion fromAxes(Vector3f xAxis, Vector3f yAxis, Vector3f zAxis) {
        return fromRotationMatrix(xAxis.x, yAxis.x, zAxis.x, xAxis.y, yAxis.y, zAxis.y, xAxis.z, yAxis.z, zAxis.z);
    }

    public Quaternion fromRotationMatrix(float m00, float m01, float m02, float m10, float m11, float m12,
            float m20, float m21, float m22) {
        float t = m00 + m11 + m22;
        if (t >= 0) {
            float s = (float) Math.sqrt(t + 1);
            w = 0.5f * s;
            s = 0.5f / s;
            x = (m21 - m12) * s;
            y = (m02 - m20) * s;
            z = (m10 - m01) * s;
        } else if (m00 > m11 && m00 > m22) {
            float s = (float) Math.sqrt(1.0f + m00 - m11 - m22);
            x = s * 0.5f;
            s = 0.5f / s;
            y = (m10 + m01) * s;
            z = (m02 + m20) * s;
            w = (m21 - m12) * s;
        } else if (m11 > m22) {
            float s = (float) Math.sqrt(1.0f + m11 - m00 - m22);
            y = s * 0.5f;
            s = 0.5f / s;
            x = (m10 + m01) * s;
            z = (m21 + m12) * s;
            w = (m02 - m20) * s;
        } else {
            float s = (float) Math.sqrt(1.0f + m22 - m00 - m11);
            z = s * 0.5f;
            s = 0.5f / s;
            x = (m02 + m20) * s;
            y = (m21 + m12) * s;
            w = (m10 - m01) * s;
        }
        return this;
    }

    /** Oriente l'axe Z vers {@code direction}, avec {@code up} vers le haut. */
    public Quaternion lookAt(Vector3f direction, Vector3f up) {
        Vector3f zAxis = direction.normalize();
        Vector3f xAxis = up.cross(direction).normalizeLocal();
        Vector3f yAxis = direction.cross(xAxis).normalizeLocal();
        return fromAxes(xAxis, yAxis, zAxis);
    }

    /** Colonne i de la matrice de rotation : 0 = gauche, 1 = haut, 2 = direction (cameras jME). */
    public Vector3f getRotationColumn(int i) {
        float n = norm();
        float norm = n == 1f ? 1f : n > 0 ? 1f / n : 0f;
        float xx = x * x * norm;
        float xy = x * y * norm;
        float xz = x * z * norm;
        float xw = x * w * norm;
        float yy = y * y * norm;
        float yz = y * z * norm;
        float yw = y * w * norm;
        float zz = z * z * norm;
        float zw = z * w * norm;
        return switch (i) {
            case 0 -> new Vector3f(1 - 2 * (yy + zz), 2 * (xy + zw), 2 * (xz - yw));
            case 1 -> new Vector3f(2 * (xy - zw), 1 - 2 * (xx + zz), 2 * (yz + xw));
            default -> new Vector3f(2 * (xz + yw), 2 * (yz - xw), 1 - 2 * (xx + yy));
        };
    }

    public float norm() {
        return w * w + x * x + y * y + z * z;
    }

    public Quaternion normalizeLocal() {
        float n = FastMath.invSqrt(norm());
        x *= n;
        y *= n;
        z *= n;
        w *= n;
        return this;
    }

    public Quaternion mult(Quaternion q) {
        return clone().multLocal(q);
    }

    public Quaternion multLocal(Quaternion q) {
        float qw = q.w;
        float qx = q.x;
        float qy = q.y;
        float qz = q.z;
        float nx = x * qw + y * qz - z * qy + w * qx;
        float ny = -x * qz + y * qw + z * qx + w * qy;
        float nz = x * qy - y * qx + z * qw + w * qz;
        float nw = -x * qx - y * qy - z * qz + w * qw;
        return set(nx, ny, nz, nw);
    }

    public Vector3f mult(Vector3f v) {
        return mult(v, new Vector3f());
    }

    public Vector3f mult(Vector3f v, Vector3f store) {
        float vx = v.x;
        float vy = v.y;
        float vz = v.z;
        store.x = w * w * vx + 2 * y * w * vz - 2 * z * w * vy + x * x * vx + 2 * y * x * vy + 2 * z * x * vz
                - z * z * vx - y * y * vx;
        store.y = 2 * x * y * vx + y * y * vy + 2 * z * y * vz + 2 * w * z * vx - z * z * vy + w * w * vy
                - 2 * x * w * vz - x * x * vy;
        store.z = 2 * x * z * vx + 2 * y * z * vy + z * z * vz - 2 * w * y * vx - y * y * vz + 2 * w * x * vy
                - x * x * vz + w * w * vz;
        return store;
    }

    public Vector3f multLocal(Vector3f v) {
        return mult(v, v);
    }

    public Quaternion inverse() {
        float n = norm();
        if (n > 0) {
            float k = 1f / n;
            return new Quaternion(-x * k, -y * k, -z * k, w * k);
        }
        return null;
    }

    public Quaternion inverseLocal() {
        Quaternion q = inverse();
        return q == null ? this : set(q);
    }

    public float dot(Quaternion q) {
        return w * q.w + x * q.x + y * q.y + z * q.z;
    }

    /** Matrice de rotation 3x3, ligne par ligne. */
    public float[] toRotationMatrix() {
        Vector3f c0 = getRotationColumn(0);
        Vector3f c1 = getRotationColumn(1);
        Vector3f c2 = getRotationColumn(2);
        return new float[] {c0.x, c1.x, c2.x, c0.y, c1.y, c2.y, c0.z, c1.z, c2.z};
    }

    @Override
    public Quaternion clone() {
        return new Quaternion(x, y, z, w);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Quaternion q && q.x == x && q.y == y && q.z == z && q.w == w;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(x) * 29791 + Float.hashCode(y) * 961 + Float.hashCode(z) * 31 + Float.hashCode(w);
    }

    @Override
    public String toString() {
        return "(" + x + ", " + y + ", " + z + ", " + w + ")";
    }
}
