package fr.eloane.gs.data;

/**
 * Lecteur d'un {@link Tp3Module} en Java pur : rendu PCM 16 bits stereo, comme la puce
 * Paula de l'Amiga (voies 0 et 3 a gauche, 1 et 2 a droite, frequence = 3 546 895 / periode,
 * cadence de 50 ticks par seconde au tempo 125).
 *
 * <p>Effets selon la numerotation TP3 (routine de LevelFE.Map) : 1/2 portamento, 3 portamento
 * vers la note, 4 vibrato, 5 et 6 (3 ou 4 + glissement de volume), 7 tremolo, 8 arpege,
 * 9 decalage d'echantillon, 10 glissement de volume (parametre signe), 11 saut de position,
 * 12 volume, 13 fin de motif, 14 commandes etendues (comme ProTracker), 15 vitesse/tempo.
 */
public final class Tp3Player {

    private static final double PAULA_CLOCK = 3_546_895.0;
    private static final int[] BASE_PERIODS = {
        856, 808, 762, 720, 678, 640, 604, 570, 538, 508, 480, 453,
        428, 404, 381, 360, 339, 320, 302, 285, 269, 254, 240, 226,
        214, 202, 190, 180, 170, 160, 151, 143, 135, 127, 120, 113};
    private static final int[] SINE = {
        0, 24, 49, 74, 97, 120, 141, 161, 180, 197, 212, 224, 235, 244, 250, 253,
        255, 253, 250, 244, 235, 224, 212, 197, 180, 161, 141, 120, 97, 74, 49, 24};
    /** Periodes par finetune (0-15, 8-15 = -8 a -1), 36 notes. */
    private static final int[][] PERIODS = new int[16][36];

    static {
        for (int ft = 0; ft < 16; ft++) {
            int s = ft < 8 ? ft : ft - 16;
            for (int n = 0; n < 36; n++) {
                PERIODS[ft][n] = (int) Math.round(BASE_PERIODS[n] * Math.pow(2, -s / 96.0));
            }
        }
    }

    private static final class Channel {
        Tp3Module.Instrument inst;
        boolean playing;
        double pos;
        int period;
        int outPeriod;
        int note;
        int finetune;
        int volume;
        int outVolume;
        int cmd;
        int param;
        int portaTarget;
        int portaSpeed;
        int vibSpeed;
        int vibDepth;
        int vibPos;
        int tremSpeed;
        int tremDepth;
        int tremPos;
        int offset;
        int loopRow;
        int loopCount;
        int delayTicks = -1;
        Tp3Module.Cell delayed;
    }

    private final Tp3Module module;
    private final int rate;
    private final Channel[] ch = new Channel[Tp3Module.CHANNELS];
    private int speed = 6;
    private int tempo = 125;
    private int tick;
    private int row;
    private int position;
    private int nextPosition = -1;
    private int nextRow;
    private int patternDelay;
    private double tickLeft;
    private boolean looped;
    private float lowL;
    private float lowR;

    public Tp3Player(Tp3Module module, int rate) {
        this.module = module;
        this.rate = rate;
        for (int i = 0; i < ch.length; i++) {
            ch[i] = new Channel();
        }
        tick = 0;
        tickLeft = 0;
        playRow();
    }

    /** Vrai une fois la chanson revenue a son debut (elle reboucle ensuite). */
    public boolean looped() {
        return looped;
    }

    /** Remplit {@code out} de {@code frames} echantillons stereo entrelaces (gauche, droite). */
    public void render(short[] out, int frames) {
        for (int f = 0; f < frames; f++) {
            if (tickLeft <= 0) {
                tickLeft += rate * 2.5 / tempo;
                if (++tick >= speed * (1 + patternDelay)) {
                    tick = 0;
                    patternDelay = 0;
                    advanceRow();
                    playRow();
                } else {
                    tickEffects();
                }
            }
            tickLeft--;
            float l = 0;
            float r = 0;
            for (int i = 0; i < ch.length; i++) {
                float v = sample(ch[i]);
                if (i == 0 || i == 3) {
                    l += v;
                } else {
                    r += v;
                }
            }
            // un peu de melange entre les cotes (la separation totale de l'Amiga fatigue au casque)
            float ml = 0.8f * l + 0.2f * r;
            float mr = 0.8f * r + 0.2f * l;
            // filtre passe-bas doux, a la maniere de la sortie audio de l'Amiga
            lowL += 0.55f * (ml - lowL);
            lowR += 0.55f * (mr - lowR);
            out[2 * f] = clip(lowL * 3.0f);
            out[2 * f + 1] = clip(lowR * 3.0f);
        }
    }

    private static short clip(float v) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
    }

    private float sample(Channel c) {
        if (!c.playing || c.inst == null || c.outPeriod <= 0) {
            return 0;
        }
        byte[] pcm = c.inst.pcm();
        int end = c.inst.loopLength() > 2 ? Math.min(pcm.length, c.inst.loopStart() + c.inst.loopLength()) : pcm.length;
        if (c.pos >= end) {
            if (c.inst.loopLength() > 2 && c.inst.loopStart() < end) {
                int len = end - c.inst.loopStart();
                c.pos = c.inst.loopStart() + (c.pos - end) % len;
            } else {
                c.playing = false;
                return 0;
            }
        }
        float v = pcm[(int) c.pos] * c.outVolume;
        c.pos += PAULA_CLOCK / c.outPeriod / rate;
        return v;
    }

    private void advanceRow() {
        if (nextPosition >= 0) {
            setPosition(nextPosition, nextRow);
            nextPosition = -1;
            return;
        }
        row++;
        if (row >= Tp3Module.ROWS) {
            setPosition(position + 1, 0);
        }
    }

    private void setPosition(int pos, int r) {
        if (pos >= module.length()) {
            pos = 0;
            looped = true;
        } else if (pos <= position && nextPosition >= 0) {
            looped = true;
        }
        position = pos;
        row = Math.min(r, Tp3Module.ROWS - 1);
    }

    private void playRow() {
        Tp3Module.Cell[] cells = module.pattern(position)[row];
        for (int i = 0; i < ch.length; i++) {
            Channel c = ch[i];
            Tp3Module.Cell cell = cells[i];
            c.cmd = cell.command();
            c.param = cell.param();
            if (c.cmd == 14 && c.param >> 4 == 0xD && (c.param & 0xF) > 0) {
                c.delayTicks = c.param & 0xF;            // ED : note retardee
                c.delayed = cell;
                c.outPeriod = c.period;
                continue;
            }
            trigger(c, cell);
            rowEffect(c);
        }
    }

    private void trigger(Channel c, Tp3Module.Cell cell) {
        if (cell.instrument() > 0 && cell.instrument() <= module.instruments().size()) {
            c.inst = module.instruments().get(cell.instrument() - 1);
            c.volume = c.inst.volume();
            c.finetune = c.inst.finetune();
        }
        if (cell.note() > 0 && cell.note() <= 36) {
            int target = PERIODS[c.finetune][cell.note() - 1];
            if (c.cmd == 3 || c.cmd == 5) {
                c.portaTarget = target;
            } else {
                c.note = cell.note();
                c.period = target;
                c.pos = 0;
                c.playing = c.inst != null;
                c.vibPos = 0;
                c.tremPos = 0;
                if (c.cmd == 9) {
                    if (c.param > 0) {
                        c.offset = c.param << 8;
                    }
                    c.pos = c.offset;
                }
            }
        }
        c.outPeriod = c.period;
        c.outVolume = c.volume;
    }

    private void rowEffect(Channel c) {
        int p = c.param;
        int x = p >> 4;
        int y = p & 0xF;
        switch (c.cmd) {
            case 3 -> {
                if (p > 0) {
                    c.portaSpeed = p;
                }
            }
            case 4 -> {
                if (x > 0) {
                    c.vibSpeed = x;
                }
                if (y > 0) {
                    c.vibDepth = y;
                }
            }
            case 7 -> {
                if (x > 0) {
                    c.tremSpeed = x;
                }
                if (y > 0) {
                    c.tremDepth = y;
                }
            }
            case 11 -> {
                nextPosition = p;
                nextRow = 0;
            }
            case 12 -> {
                c.volume = Math.min(64, p);
                c.outVolume = c.volume;
            }
            case 13 -> {
                if (nextPosition < 0) {
                    nextPosition = position + 1;
                }
                nextRow = p < Tp3Module.ROWS ? p : 0;
            }
            case 14 -> extended(c, x, y);
            case 15 -> {
                if (p > 0 && p < 0x20) {
                    speed = p;
                } else if (p >= 0x20) {
                    tempo = p;
                }
            }
            default -> {
            }
        }
    }

    private void extended(Channel c, int x, int y) {
        switch (x) {
            case 1 -> c.period = Math.max(113, c.period - y);
            case 2 -> c.period = Math.min(856, c.period + y);
            case 5 -> c.finetune = y;
            case 6 -> {
                if (y == 0) {
                    c.loopRow = row;
                } else if (c.loopCount == 0) {
                    c.loopCount = y;
                    nextPosition = position;
                    nextRow = c.loopRow;
                } else if (--c.loopCount > 0) {
                    nextPosition = position;
                    nextRow = c.loopRow;
                }
            }
            case 0xA -> c.volume = Math.min(64, c.volume + y);
            case 0xB -> c.volume = Math.max(0, c.volume - y);
            case 0xE -> patternDelay = y;
            default -> {
            }
        }
        c.outPeriod = c.period;
        c.outVolume = c.volume;
    }

    private void tickEffects() {
        for (Channel c : ch) {
            int p = c.param;
            c.outPeriod = c.period;
            c.outVolume = c.volume;
            switch (c.cmd) {
                case 1 -> c.period = Math.max(113, c.period - p);
                case 2 -> c.period = Math.min(856, c.period + p);
                case 3 -> tonePorta(c);
                case 4 -> vibrato(c);
                case 5 -> {
                    tonePorta(c);
                    volumeSlide(c);
                }
                case 6 -> {
                    vibrato(c);
                    volumeSlide(c);
                }
                case 7 -> tremolo(c);
                case 8 -> arpeggio(c);
                case 10 -> volumeSlide(c);
                case 14 -> extendedTick(c);
                default -> {
                }
            }
            if (c.cmd == 1 || c.cmd == 2 || c.cmd == 3 || c.cmd == 5) {
                c.outPeriod = c.period;
            }
        }
    }

    private void extendedTick(Channel c) {
        int x = c.param >> 4;
        int y = c.param & 0xF;
        if (x == 9 && y > 0 && tick % y == 0) {
            c.pos = 0;                                       // E9 : redeclenchement
        } else if (x == 0xC && tick == y) {
            c.volume = 0;                                    // EC : coupure
            c.outVolume = 0;
        } else if (x == 0xD && c.delayTicks == tick && c.delayed != null) {
            trigger(c, c.delayed);                           // ED : note retardee
            c.delayed = null;
            c.delayTicks = -1;
        }
    }

    private void tonePorta(Channel c) {
        if (c.portaTarget == 0) {
            return;
        }
        if (c.period < c.portaTarget) {
            c.period = Math.min(c.portaTarget, c.period + c.portaSpeed);
        } else if (c.period > c.portaTarget) {
            c.period = Math.max(c.portaTarget, c.period - c.portaSpeed);
        }
    }

    private static void volumeSlide(Channel c) {
        c.volume = Math.max(0, Math.min(64, c.volume + (byte) c.param));
        c.outVolume = c.volume;
    }

    private static void vibrato(Channel c) {
        int delta = SINE[c.vibPos & 31] * c.vibDepth >> 7;
        c.outPeriod = c.period + ((c.vibPos & 32) != 0 ? -delta : delta);
        c.vibPos = c.vibPos + c.vibSpeed & 63;
    }

    private static void tremolo(Channel c) {
        int delta = SINE[c.tremPos & 31] * c.tremDepth >> 6;
        c.outVolume = Math.max(0, Math.min(64, c.volume + ((c.tremPos & 32) != 0 ? -delta : delta)));
        c.tremPos = c.tremPos + c.tremSpeed & 63;
    }

    private void arpeggio(Channel c) {
        int step = switch (tick % 3) {
            case 1 -> c.param >> 4;
            case 2 -> c.param & 0xF;
            default -> 0;
        };
        if (c.note > 0) {
            c.outPeriod = PERIODS[c.finetune][Math.min(35, c.note - 1 + step)];
        }
    }
}
