package fr.eloane.gs.engine.audio;

import fr.eloane.gs.engine.scene.Node;

/**
 * Son place dans la scene. Positionnel : volume selon la distance (modele « inverse distance
 * clamped » d'OpenAL, ce que faisait jME) et panoramique stereo selon la direction, mis a jour
 * a chaque pas par {@link AudioRenderer}.
 */
public class AudioNode extends Node {

    private final AudioData data;
    private boolean positional = true;
    private boolean looping;
    private float volume = 1f;
    private float pitch = 1f;
    private float refDistance = 10f;
    private float maxDistance = 200f;
    private Voice voice;

    public AudioNode(AudioData data, AudioKey key) {
        super(key == null ? "son" : key.name());
        this.data = data;
    }

    public AudioData getAudioData() {
        return data;
    }

    public void setPositional(boolean on) {
        positional = on;
    }

    public boolean isPositional() {
        return positional;
    }

    /** Pas de reverberation : sans effet. */
    public void setReverbEnabled(boolean on) {
    }

    public void setRefDistance(float d) {
        refDistance = d;
    }

    public void setMaxDistance(float d) {
        maxDistance = d;
    }

    public void setVolume(float v) {
        volume = v;
        if (voice != null) {
            voice.baseVolume = v;
        }
    }

    public float getVolume() {
        return volume;
    }

    public void setPitch(float p) {
        pitch = p;
        if (voice != null) {
            voice.pitch = p;
        }
    }

    public void setLooping(boolean on) {
        looping = on;
        if (voice != null) {
            voice.loop = on;
        }
    }

    public boolean isLooping() {
        return looping;
    }

    float refDistance() {
        return refDistance;
    }

    float maxDistance() {
        return maxDistance;
    }

    /** Joue le son (relance s'il jouait deja). */
    public void play() {
        if (voice != null && !voice.finished) {
            if (voice.paused) {
                voice.paused = false;
                return;
            }
            voice.finished = true;
        }
        voice = AudioRenderer.current().start(this, data, looping);
    }

    /** Une lecture de plus, independante des autres (bruitages). */
    public void playInstance() {
        AudioRenderer.current().start(this, data, false);
    }

    public void pause() {
        if (voice != null) {
            voice.paused = true;
        }
    }

    public void stop() {
        if (voice != null) {
            voice.finished = true;
            voice = null;
        }
        AudioRenderer.current().stopInstances(this);
    }

    public AudioSource.Status getStatus() {
        if (voice == null || voice.finished) {
            return AudioSource.Status.Stopped;
        }
        return voice.paused ? AudioSource.Status.Paused : AudioSource.Status.Playing;
    }
}
