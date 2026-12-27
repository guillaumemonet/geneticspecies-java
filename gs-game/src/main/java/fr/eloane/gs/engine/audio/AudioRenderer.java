package fr.eloane.gs.engine.audio;

import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.kit.audio.Source;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Les sons du jeu, sur le melangeur du kit (OpenAL ou Java Sound sur PC, AudioTrack sur
 * Android) : chaque lecture est une voix reechantillonnee, placee en stereo selon sa position
 * par rapport a l'oreille.
 */
public final class AudioRenderer implements Source {

    private static volatile AudioRenderer current = new AudioRenderer(44100);

    private final int rate;
    private final CopyOnWriteArrayList<Voice> voices = new CopyOnWriteArrayList<>();
    private final Listener listener = new Listener();
    private volatile boolean paused;

    public AudioRenderer(int rate) {
        this.rate = rate;
    }

    /** Le rendu des sons en usage (un seul jeu par processus). */
    public static AudioRenderer current() {
        return current;
    }

    public static void setCurrent(AudioRenderer r) {
        current = r;
    }

    public Listener listener() {
        return listener;
    }

    public void pauseAll(boolean on) {
        paused = on;
    }

    Voice start(AudioNode node, AudioData data, boolean loop) {
        Voice v = new Voice(node, data, loop);
        v.pitch = 1f;
        gains(v);
        voices.add(v);
        return v;
    }

    void stopInstances(AudioNode node) {
        for (Voice v : voices) {
            if (v.node == node) {
                v.finished = true;
            }
        }
    }

    /** Arrete tout. */
    public void stopAll() {
        for (Voice v : voices) {
            v.finished = true;
        }
    }

    /** Pas du jeu : volumes et panoramiques d'apres les positions. */
    public void update() {
        for (Voice v : voices) {
            if (v.finished) {
                voices.remove(v);
            } else {
                v.baseVolume = v.node.getVolume();
                gains(v);
            }
        }
    }

    private void gains(Voice v) {
        float k = v.baseVolume * listener.getVolume();
        if (!v.node.isPositional()) {
            v.targetLeft = k;
            v.targetRight = k;
            return;
        }
        Vector3f d = v.node.getWorldTranslation().subtractLocal(listener.getLocation());
        float dist = d.length();
        float ref = v.node.refDistance();
        float clamped = Math.max(ref, Math.min(v.node.maxDistance(), dist));
        float g = ref / (ref + (clamped - ref));
        // panoramique a puissance constante : x = cote droit de l'oreille
        float pan = 0;
        if (dist > 1e-3f) {
            pan = -d.dot(listener.getLeft()) / dist;
        }
        double a = (pan + 1) * Math.PI / 4;
        v.targetLeft = k * g * (float) Math.cos(a) * 1.41421356f * 0.7071f;
        v.targetRight = k * g * (float) Math.sin(a) * 1.41421356f * 0.7071f;
    }

    @Override
    public void mix(float[] out, int frames) {
        if (paused) {
            return;
        }
        for (Voice v : voices) {
            if (!v.mix(out, frames, rate)) {
                v.finished = true;
            }
        }
    }
}
