package fr.eloane.gs.engine.scene.shape;

import fr.eloane.gs.engine.scene.Mesh;
import fr.eloane.gs.engine.scene.VertexBuffer;

/** Rectangle de {@code width x height}, coin bas gauche a l'origine, face vers +Z. */
public class Quad extends Mesh {

    private float width;
    private float height;

    public Quad(float width, float height) {
        this(width, height, false);
    }

    /** @param flipCoords coordonnees de texture retournees verticalement */
    public Quad(float width, float height, boolean flipCoords) {
        updateGeometry(width, height, flipCoords);
    }

    public final void updateGeometry(float w, float h) {
        updateGeometry(w, h, false);
    }

    public final void updateGeometry(float w, float h, boolean flipCoords) {
        width = w;
        height = h;
        setBuffer(VertexBuffer.Type.Position, 3, new float[] {0, 0, 0, w, 0, 0, w, h, 0, 0, h, 0});
        setBuffer(VertexBuffer.Type.TexCoord, 2, flipCoords ? new float[] {0, 1, 1, 1, 1, 0, 0, 0}
                : new float[] {0, 0, 1, 0, 1, 1, 0, 1});
        setBuffer(VertexBuffer.Type.Index, 3, new short[] {0, 1, 2, 0, 2, 3});
        updateBound();
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }
}
