package fr.eloane.gs.engine.scene;

import fr.eloane.gs.engine.util.BufferUtils;
import java.nio.Buffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.EnumMap;
import java.util.Map;

/**
 * Triangles a trace : tampons de sommets et d'indices. Le rendu les envoie au GPU a la
 * premiere utilisation, puis a chaque changement ({@link VertexBuffer#updateData}).
 */
public class Mesh {

    private final Map<VertexBuffer.Type, VertexBuffer> buffers = new EnumMap<>(VertexBuffer.Type.class);
    /** Objets du GPU, tenus par le rendu ; {@link #gpuContext} dit pour quel contexte. */
    public Object gpu;
    public int gpuContext = -1;
    private float radius = -1;
    private int generation;
    private final float[] center = new float[3];

    public void setBuffer(VertexBuffer.Type type, int components, FloatBuffer data) {
        put(type, components, data);
    }

    public void setBuffer(VertexBuffer.Type type, int components, float[] data) {
        put(type, components, BufferUtils.createFloatBuffer(data));
    }

    public void setBuffer(VertexBuffer.Type type, int components, IntBuffer data) {
        put(type, components, data);
    }

    public void setBuffer(VertexBuffer.Type type, int components, ShortBuffer data) {
        put(type, components, data);
    }

    public void setBuffer(VertexBuffer.Type type, int components, int[] data) {
        put(type, components, BufferUtils.createIntBuffer(data));
    }

    public void setBuffer(VertexBuffer.Type type, int components, short[] data) {
        put(type, components, BufferUtils.createShortBuffer(data));
    }

    private void put(VertexBuffer.Type type, int components, Buffer data) {
        VertexBuffer old = buffers.get(type);
        VertexBuffer vb = new VertexBuffer(type, components, data);
        buffers.put(type, vb);
        generation++;
        radius = -1;
    }

    public VertexBuffer getBuffer(VertexBuffer.Type type) {
        return buffers.get(type);
    }

    public FloatBuffer getFloatBuffer(VertexBuffer.Type type) {
        VertexBuffer vb = buffers.get(type);
        return vb == null ? null : (FloatBuffer) vb.getData();
    }

    public void clearBuffer(VertexBuffer.Type type) {
        buffers.remove(type);
    }

    public int getVertexCount() {
        VertexBuffer p = buffers.get(VertexBuffer.Type.Position);
        return p == null ? 0 : p.getData().limit() / p.getNumComponents();
    }

    public int getTriangleCount() {
        VertexBuffer i = buffers.get(VertexBuffer.Type.Index);
        return i == null ? getVertexCount() / 3 : i.getData().limit() / 3;
    }

    /** Recalcule la sphere englobante (culling). */
    public void updateBound() {
        radius = -1;
    }

    /** Centre et rayon de la sphere englobante, en coordonnees du maillage : {x, y, z, r}. */
    public float[] bound() {
        if (radius < 0) {
            FloatBuffer p = getFloatBuffer(VertexBuffer.Type.Position);
            if (p == null || p.limit() < 3) {
                return new float[] {0, 0, 0, 0};
            }
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = 0; i + 2 < p.limit(); i += 3) {
                for (int k = 0; k < 3; k++) {
                    float v = p.get(i + k);
                    min[k] = Math.min(min[k], v);
                    max[k] = Math.max(max[k], v);
                }
            }
            float r = 0;
            for (int k = 0; k < 3; k++) {
                center[k] = (min[k] + max[k]) / 2;
                r += (max[k] - min[k]) * (max[k] - min[k]) / 4;
            }
            radius = (float) Math.sqrt(r);
        }
        return new float[] {center[0], center[1], center[2], radius};
    }

    /** Version des tampons, pour savoir si le GPU est a jour. */
    public int version() {
        int v = generation * 1_000_003;
        for (VertexBuffer b : buffers.values()) {
            v += b.version;
        }
        return v;
    }
}
