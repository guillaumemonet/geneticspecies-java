package fov.gs.jme;

import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioNode;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.util.BufferUtils;
import fov.gs.data.SampleBank;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Sons du niveau joues dans jME, crees en memoire depuis LevelNN.Samples : chaque son
 * garde sa frequence d'origine (lue dans son en-tete) et son volume.
 */
final class Sounds {

    /** Distance (en cellules) en dessous de laquelle le son est a plein volume. */
    private static final float REF_DISTANCE = 4f;
    private static final float MAX_DISTANCE = 64f;

    private final SampleBank bank;
    private final Node root;
    private final Map<Integer, AudioNode> nodes = new HashMap<>();

    Sounds(SampleBank bank, Node root) {
        this.bank = bank;
        this.root = root;
    }

    /** Joue le son a la position donnee ; ignore les numeros nuls ou absents. */
    void play(int sound, Vector3f where) {
        if (sound <= 0 || sound >= SampleBank.SOUNDS || !bank.exists(sound)) {
            return;
        }
        AudioNode n = nodes.computeIfAbsent(sound, this::create);
        n.setLocalTranslation(where);
        n.updateGeometricState();
        n.playInstance();
    }

    /**
     * Source d'ambiance a cette position (volume selon la distance, comme la routine $524A4
     * du jeu), en boucle si l'en-tete du son l'indique ; null si le son n'existe pas.
     */
    AudioNode loop(int sound, Vector3f where) {
        if (sound <= 0 || sound >= SampleBank.SOUNDS || !bank.exists(sound)) {
            return null;
        }
        AudioNode n = create(sound);
        // en-tete du son : les sons d'ambiance se designent eux-memes comme suite (boucle)
        n.setLooping(bank.info(sound).loops());
        n.setLocalTranslation(where);
        n.updateGeometricState();
        n.play();
        return n;
    }

    /** Arrete et retire une source d'ambiance. */
    void stop(AudioNode n) {
        if (n != null) {
            n.stop();
            n.removeFromParent();
        }
    }

    private AudioNode create(int sound) {
        SampleBank.Sound info = bank.info(sound);
        byte[] pcm = bank.pcm(sound);
        // OpenAL attend du 8 bits non signe ; l'Amiga stocke du signe
        ByteBuffer buf = BufferUtils.createByteBuffer(pcm.length);
        for (byte b : pcm) {
            buf.put((byte) (b + 128));
        }
        buf.flip();
        AudioBuffer ab = new AudioBuffer();
        ab.setupFormat(1, 8, info.frequency());
        ab.updateData(buf);
        AudioNode n = new AudioNode(ab, new AudioKey("genetic-species-son-" + sound));
        n.setPositional(true);
        n.setReverbEnabled(true);                      // reverberation de l'environnement (Main)
        n.setRefDistance(REF_DISTANCE);
        n.setMaxDistance(MAX_DISTANCE);
        n.setVolume(info.volume() / 256f);
        n.setLooping(false);
        root.attachChild(n);
        return n;
    }
}
