package fov.gs.data;

import java.util.Arrays;

/**
 * Fichier {@code LevelNN.Samples} : bruitages du niveau, PCM 8 bits signe, mono.
 *
 * <p>Table de 256 pointeurs (voir {@link GsFile}), un par numero de son ; elle
 * correspond a {@code AHIA_Sounds = 256} dans l'appel a {@code AHI_AllocAudio}. Chaque
 * pointeur vise le debut des echantillons, precede d'un en-tete de 16 octets :
 * <pre>
 *  -16  LONG  non identifie (0)
 *  -12  WORD  volume, 0x0100 = 1.0 (multiplie le volume calcule par le jeu)
 *  -10  WORD  priorite : un son n'en remplace un autre que s'il est plus prioritaire
 *   -8  WORD  son joue ensuite en boucle (AHIP_LoopSound), FFFF = aucun
 *   -6  WORD  frequence d'echantillonnage en Hz (AHIP_Freq)
 *   -4  LONG  nombre d'echantillons
 * </pre>
 * Champs lus dans le code de l'executable : chargement a $5469C (AHI_LoadSound avec
 * la longueur a -4), lecture a $52346 (AHI_PlayA, liste de tags a $56CD8).
 */
public final class SampleBank {

    public static final int SOUNDS = 256;
    public static final int HEADER = 16;

    /** Description d'un son. */
    public record Sound(int number, int frequency, int volume, int priority, int loopSound, int length) {

        /** Vrai si un son en boucle prend la suite. */
        public boolean loops() {
            return loopSound != 0xFFFF;
        }
    }

    private final byte[] data;
    private final int[] starts = new int[SOUNDS];
    private final String origin;

    public SampleBank(GsFile file) {
        this.data = file.payload();
        this.origin = file.name();
        if (file.tableEntries() != SOUNDS) {
            throw new GsFormatException(origin + " : " + file.tableEntries() + " entrees, 256 attendues");
        }
        for (int i = 0; i < SOUNDS; i++) {
            int o = file.pointer(i);
            if (o != -1) {
                Bytes.require(data, o - HEADER, HEADER, origin + " en-tete du son " + i);
                Bytes.require(data, o, Bytes.s32(data, o - 4), origin + " son " + i);
            }
            starts[i] = o;
        }
    }

    public boolean exists(int sound) {
        return starts[sound] != -1;
    }

    public Sound info(int sound) {
        int o = starts[sound];
        if (o == -1) {
            throw new IllegalArgumentException(origin + " : son " + sound + " absent");
        }
        return new Sound(sound, Bytes.u16(data, o - 6), Bytes.u16(data, o - 12), Bytes.u16(data, o - 10),
                Bytes.u16(data, o - 8), Bytes.s32(data, o - 4));
    }

    /** Numero du premier son qui partage les memes donnees, ou le son lui-meme. */
    public int canonical(int sound) {
        for (int i = 0; i < sound; i++) {
            if (starts[i] != -1 && starts[i] == starts[sound]) {
                return i;
            }
        }
        return sound;
    }

    /** Echantillons signes du son. */
    public byte[] pcm(int sound) {
        Sound s = info(sound);
        return Arrays.copyOfRange(data, starts[sound], starts[sound] + s.length());
    }
}
