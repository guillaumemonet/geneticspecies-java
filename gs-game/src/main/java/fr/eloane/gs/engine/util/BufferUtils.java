package fr.eloane.gs.engine.util;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/** Tampons directs dans l'ordre des octets de la machine (ce qu'attend OpenGL). */
public final class BufferUtils {

    private BufferUtils() {
    }

    public static ByteBuffer createByteBuffer(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }

    public static FloatBuffer createFloatBuffer(int size) {
        return createByteBuffer(size * 4).asFloatBuffer();
    }

    public static FloatBuffer createFloatBuffer(float... data) {
        FloatBuffer b = createFloatBuffer(data.length);
        b.put(data).flip();
        return b;
    }

    public static IntBuffer createIntBuffer(int size) {
        return createByteBuffer(size * 4).asIntBuffer();
    }

    public static IntBuffer createIntBuffer(int... data) {
        IntBuffer b = createIntBuffer(data.length);
        b.put(data).flip();
        return b;
    }

    public static ShortBuffer createShortBuffer(int size) {
        return createByteBuffer(size * 2).asShortBuffer();
    }

    public static ShortBuffer createShortBuffer(short... data) {
        ShortBuffer b = createShortBuffer(data.length);
        b.put(data).flip();
        return b;
    }
}
