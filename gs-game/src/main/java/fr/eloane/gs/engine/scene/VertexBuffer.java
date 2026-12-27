package fr.eloane.gs.engine.scene;

import java.nio.Buffer;

/** Tampon de sommets d'un maillage (positions, coordonnees de texture, couleurs, indices). */
public final class VertexBuffer {

    public enum Type {
        Position, TexCoord, Color, Normal, Index, Size, Life
    }

    private final Type type;
    private final int components;
    private Buffer data;
    /** Incremente a chaque changement : le rendu renvoie alors les donnees au GPU. */
    int version;

    VertexBuffer(Type type, int components, Buffer data) {
        this.type = type;
        this.components = components;
        this.data = data;
    }

    public Type getBufferType() {
        return type;
    }

    public int getNumComponents() {
        return components;
    }

    public Buffer getData() {
        return data;
    }

    /** Nouvelles donnees, ou les memes modifiees sur place. */
    public void updateData(Buffer d) {
        data = d;
        version++;
    }

    public void setUpdateNeeded() {
        version++;
    }

    public int getVersion() {
        return version;
    }
}
