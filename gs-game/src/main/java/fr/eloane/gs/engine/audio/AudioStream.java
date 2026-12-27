package fr.eloane.gs.engine.audio;

import java.io.InputStream;

/** Son lu en flux, au fil de la lecture (sur le fil audio). */
public class AudioStream extends AudioData {

    InputStream in;

    public void updateData(InputStream in, float duration) {
        this.in = in;
    }
}
