package fr.eloane.gs.engine.texture;

import fr.eloane.gs.engine.texture.image.ColorSpace;
import java.nio.ByteBuffer;

/** Pixels d'une texture, en RGBA 8 bits, premiere rangee = bas de l'image (OpenGL). */
public class Image {

    public enum Format {
        RGBA8, RGB8, Luminance8, Alpha8
    }

    private final Format format;
    private final int width;
    private final int height;
    private ByteBuffer data;
    /** Incremente a chaque {@link #setData} : la texture est renvoyee au GPU. */
    private int version;

    public Image(Format format, int width, int height, ByteBuffer data, ColorSpace space) {
        this(format, width, height, data);
    }

    public Image(Format format, int width, int height, ByteBuffer data) {
        this.format = format;
        this.width = width;
        this.height = height;
        this.data = data;
    }

    public Format getFormat() {
        return format;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public ByteBuffer getData(int i) {
        return data;
    }

    public ByteBuffer getData() {
        return data;
    }

    public void setData(ByteBuffer d) {
        data = d;
        version++;
    }

    public void setData(int i, ByteBuffer d) {
        setData(d);
    }

    public void setUpdateNeeded() {
        version++;
    }

    public int version() {
        return version;
    }
}
