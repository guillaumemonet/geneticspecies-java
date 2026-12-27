package fr.eloane.gs.engine.audio;

import java.io.IOException;

/** Une lecture en cours, melangee sur le fil audio. */
final class Voice {

    final AudioNode node;
    final AudioData data;
    final int channels;
    final int bits;
    final float rate;
    volatile boolean loop;
    volatile boolean finished;
    volatile boolean paused;
    volatile float baseVolume;
    volatile float pitch;
    /** Gains gauche et droite voulus (position, volume) ; ceux du mixage les suivent en douceur. */
    volatile float targetLeft;
    volatile float targetRight;
    private float left = -1;
    private float right;
    private double pos;
    // flux : morceau courant
    private byte[] chunk = new byte[0];
    private int chunkFrames;
    private double chunkStart;

    Voice(AudioNode node, AudioData data, boolean loop) {
        this.node = node;
        this.data = data;
        this.channels = data.getChannels();
        this.bits = data.getBitsPerSample();
        this.rate = data.getSampleRate();
        this.loop = loop;
        this.baseVolume = node.getVolume();
        this.pitch = 1f;
    }

    /** Ajoute la voix a {@code out} (stereo entrelacee) ; faux quand elle est finie. */
    boolean mix(float[] out, int frames, int outRate) {
        if (finished) {
            return false;
        }
        if (paused) {
            return true;
        }
        if (left < 0) {
            left = targetLeft;
            right = targetRight;
        }
        double step = rate * pitch / outRate;
        float smooth = 1f / 256;
        for (int i = 0; i < frames; i++) {
            float l;
            float r;
            if (data instanceof AudioBuffer b) {
                int n = b.frames();
                if (n == 0) {
                    finished = true;
                    return false;
                }
                if (pos >= n) {
                    if (!loop) {
                        finished = true;
                        return false;
                    }
                    pos %= n;
                }
                int f = (int) pos;
                float t = (float) (pos - f);
                int g = f + 1 < n ? f + 1 : loop ? 0 : f;
                l = lerp(b.data, f, g, t, 0);
                r = channels == 2 ? lerp(b.data, f, g, t, 1) : l;
            } else {
                if (!fill((int) pos + 2)) {
                    finished = true;
                    return false;
                }
                int f = (int) (pos - chunkStart);
                float t = (float) (pos - Math.floor(pos));
                int g = Math.min(f + 1, chunkFrames - 1);
                l = lerp(chunk, f, g, t, 0);
                r = channels == 2 ? lerp(chunk, f, g, t, 1) : l;
            }
            left += (targetLeft - left) * smooth;
            right += (targetRight - right) * smooth;
            out[2 * i] += l * left;
            out[2 * i + 1] += r * right;
            pos += step;
        }
        return true;
    }

    private float lerp(byte[] d, int f, int g, float t, int c) {
        float a = AudioData.sample(d, f, c, channels, bits);
        float b = AudioData.sample(d, g, c, channels, bits);
        return a + (b - a) * t;
    }

    /** Flux : garde en memoire les trames jusqu'a {@code upTo} (exclue). */
    private boolean fill(int upTo) {
        AudioStream s = (AudioStream) data;
        int frameBytes = channels * bits / 8;
        // on jette ce qui est passe
        int keepFrom = (int) Math.floor(pos - chunkStart);
        if (keepFrom > 4096) {
            int drop = keepFrom - 1;
            byte[] rest = new byte[(chunkFrames - drop) * frameBytes];
            System.arraycopy(chunk, drop * frameBytes, rest, 0, rest.length);
            chunk = rest;
            chunkFrames -= drop;
            chunkStart += drop;
        }
        while (chunkStart + chunkFrames < upTo) {
            if (s.in == null) {
                return false;
            }
            byte[] more = new byte[4096 * frameBytes];
            int got;
            try {
                got = s.in.read(more, 0, more.length);
            } catch (IOException | RuntimeException e) {
                got = -1;
            }
            if (got <= 0) {
                return chunkStart + chunkFrames > pos;
            }
            got -= got % frameBytes;
            byte[] all = new byte[chunk.length + got];
            System.arraycopy(chunk, 0, all, 0, chunk.length);
            System.arraycopy(more, 0, all, chunk.length, got);
            chunk = all;
            chunkFrames = chunk.length / frameBytes;
        }
        return true;
    }
}
