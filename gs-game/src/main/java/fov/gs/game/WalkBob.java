package fov.gs.game;

/**
 * Balancement de la marche, comme le jeu, compte en ticks de 1/50 s.
 *
 * <p>Etat ($6C du joueur, 0 a 2) : apres 8 ticks de suite avec une touche de deplacement
 * tenue, il passe a 2 ; touches lachees, il baisse d'un cran tous les 32 ticks ($537A0).
 * Le compteur $70 avance a chaque tick ($5357C) et repart de 0 quand le balancement
 * commence.
 *
 * <p>A chaque image ($54798) :
 * <ul>
 * <li>la hauteur des yeux (+0x58 du corps, 0 a 255 sur la hauteur d'un mur) monte de
 * |sin| (table de 32 mots en $3F1F8, demi-onde par 32 ticks) fois l'amplitude +0x40 / 65536,
 * doublee dans l'etat 2 ; la vue ne descend jamais sous sa hauteur de repos ;</li>
 * <li>l'arme en main est decalee par l'entree 3 du fichier Winsiz : 3 etats de 64 mots,
 * indexes par le compteur sur 64 ticks (un arc d'un cote puis de l'autre).</li>
 * </ul>
 */
final class WalkBob {

    static final float TICK = 1f / 50f;
    private static final int START_TICKS = 8;
    private static final int STEP_TICKS = 32;

    private int state;
    private int counter;
    private int moving;
    private float clock;

    /** Avance l'etat d'autant de ticks que {@code tpf} en contient. */
    void update(float tpf, boolean input) {
        clock = Math.min(clock + tpf, 0.2f);
        while (clock >= TICK) {
            clock -= TICK;
            tick(input);
        }
    }

    private void tick(boolean input) {
        counter = counter + 1 & 0xFFFF;
        if (input) {
            if (++moving >= START_TICKS) {
                if (state == 0) {
                    counter = 0;
                    state = 2;
                } else if ((counter & STEP_TICKS - 1) == 0) {
                    state = 2;
                }
            }
        } else {
            moving = 0;
            if ((counter & STEP_TICKS - 1) == 0 && state > 0) {
                state--;
            }
        }
    }

    /** Arret net (changement de niveau, mort). */
    void reset() {
        state = 0;
        moving = 0;
    }

    int state() {
        return state;
    }

    /** Index dans la table de l'arme (0-63). */
    int weaponPhase() {
        return counter & 63;
    }

    /** Hausse des yeux en 1/256 de hauteur de mur pour l'amplitude {@code amplitude} (+0x40). */
    int eyeRise(int amplitude) {
        if (state == 0) {
            return 0;
        }
        int s = SINE[counter & STEP_TICKS - 1];
        if (state == 2) {
            s += s;
        }
        return (s * (amplitude & 0xFFFF)) >>> 16;
    }

    /** |sin| sur 32 pas, amplitude 0x7FFF : les memes valeurs que la table du jeu en $3F1F8. */
    private static final int[] SINE = new int[STEP_TICKS];

    static {
        for (int i = 0; i < STEP_TICKS; i++) {
            SINE[i] = (int) (0x7FFF * Math.sin((i + 0.5) * Math.PI / STEP_TICKS));
        }
    }
}
