package fr.eloane.gs.engine.audio;

/** Son : en memoire ({@link AudioBuffer}) ou lu en flux ({@link AudioStream}). */
public abstract class AudioData {

    protected int channels = 1;
    protected int bits = 8;
    protected int rate = 22050;

    /**
     * @param bits 8 (non signe, comme OpenAL) ou 16 (signe, petit-boutiste)
     */
    public void setupFormat(int channels, int bits, int rate) {
        if (channels < 1 || channels > 2 || bits != 8 && bits != 16 || rate <= 0) {
            throw new IllegalArgumentException(channels + " voies, " + bits + " bits, " + rate + " Hz");
        }
        this.channels = channels;
        this.bits = bits;
        this.rate = rate;
    }

    public int getChannels() {
        return channels;
    }

    public int getBitsPerSample() {
        return bits;
    }

    public int getSampleRate() {
        return rate;
    }

    /** Valeur d'un echantillon, de -1 a 1. */
    static float sample(byte[] b, int frame, int channel, int channels, int bits) {
        if (bits == 8) {
            return ((b[frame * channels + channel] & 0xFF) - 128) / 128f;
        }
        int i = (frame * channels + channel) * 2;
        return (short) ((b[i] & 0xFF) | b[i + 1] << 8) / 32768f;
    }
}
