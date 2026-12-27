package fr.eloane.gs.engine.math;

/** Matrice 4x4 colonne par colonne (ordre d'OpenGL), pour le rendu. */
public final class Matrix4f {

    /** m[col * 4 + ligne]. */
    public final float[] m = new float[16];

    public Matrix4f() {
        loadIdentity();
    }

    public Matrix4f loadIdentity() {
        java.util.Arrays.fill(m, 0);
        m[0] = 1;
        m[5] = 1;
        m[10] = 1;
        m[15] = 1;
        return this;
    }

    public Matrix4f set(Matrix4f o) {
        System.arraycopy(o.m, 0, m, 0, 16);
        return this;
    }

    public float get(int row, int col) {
        return m[col * 4 + row];
    }

    public void set(int row, int col, float v) {
        m[col * 4 + row] = v;
    }

    /** this = a * b. */
    public Matrix4f mult(Matrix4f a, Matrix4f b) {
        float[] r = new float[16];
        for (int c = 0; c < 4; c++) {
            for (int row = 0; row < 4; row++) {
                float s = 0;
                for (int k = 0; k < 4; k++) {
                    s += a.m[k * 4 + row] * b.m[c * 4 + k];
                }
                r[c * 4 + row] = s;
            }
        }
        System.arraycopy(r, 0, m, 0, 16);
        return this;
    }

    /** Translation, rotation, echelle : M = T * R * S. */
    public Matrix4f fromTransform(Vector3f t, Quaternion q, Vector3f s) {
        Vector3f c0 = q.getRotationColumn(0);
        Vector3f c1 = q.getRotationColumn(1);
        Vector3f c2 = q.getRotationColumn(2);
        m[0] = c0.x * s.x;
        m[1] = c0.y * s.x;
        m[2] = c0.z * s.x;
        m[3] = 0;
        m[4] = c1.x * s.y;
        m[5] = c1.y * s.y;
        m[6] = c1.z * s.y;
        m[7] = 0;
        m[8] = c2.x * s.z;
        m[9] = c2.y * s.z;
        m[10] = c2.z * s.z;
        m[11] = 0;
        m[12] = t.x;
        m[13] = t.y;
        m[14] = t.z;
        m[15] = 1;
        return this;
    }

    /** Matrice de vue d'une camera jME : axes gauche (direction x haut), haut, direction. */
    public Matrix4f fromFrame(Vector3f location, Vector3f direction, Vector3f up) {
        Vector3f fwd = direction.clone();
        Vector3f side = fwd.cross(up);
        Vector3f u = side.cross(fwd);
        loadIdentity();
        set(0, 0, side.x);
        set(0, 1, side.y);
        set(0, 2, side.z);
        set(0, 3, -side.dot(location));
        set(1, 0, u.x);
        set(1, 1, u.y);
        set(1, 2, u.z);
        set(1, 3, -u.dot(location));
        set(2, 0, -fwd.x);
        set(2, 1, -fwd.y);
        set(2, 2, -fwd.z);
        set(2, 3, fwd.dot(location));
        return this;
    }

    public Matrix4f perspective(float fovY, float aspect, float near, float far) {
        float f = (float) (1.0 / Math.tan(Math.toRadians(fovY) / 2));
        java.util.Arrays.fill(m, 0);
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) / (near - far);
        m[11] = -1;
        m[14] = 2 * far * near / (near - far);
        return this;
    }

    public Matrix4f ortho(float left, float right, float bottom, float top, float near, float far) {
        loadIdentity();
        m[0] = 2 / (right - left);
        m[5] = 2 / (top - bottom);
        m[10] = -2 / (far - near);
        m[12] = -(right + left) / (right - left);
        m[13] = -(top + bottom) / (top - bottom);
        m[14] = -(far + near) / (far - near);
        return this;
    }

    /** {x, y, z, w} = M * (x, y, z, 1). */
    public float[] transform(float x, float y, float z) {
        return new float[] {
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
            m[3] * x + m[7] * y + m[11] * z + m[15]};
    }
}
