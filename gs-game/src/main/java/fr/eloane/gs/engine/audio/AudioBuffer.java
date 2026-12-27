package fr.eloane.gs.engine.audio;

import java.nio.ByteBuffer;

/** Son entierement en memoire. */
public class AudioBuffer extends AudioData {

    byte[] data = new byte[0];

    public void updateData(ByteBuffer buf) {
        ByteBuffer b = buf.duplicate();
        b.rewind();
        data = new byte[b.remaining()];
        b.get(data);
    }

    /** Nombre de trames (echantillons par voie). */
    int frames() {
        return data.length / (channels * bits / 8);
    }

    public float getDuration() {
        return frames() / (float) rate;
    }
}
