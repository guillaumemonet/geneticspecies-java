package fov.gs.data;

/**
 * Interpreteur des scripts de niveau (fichiers StageNN, voir {@link StageFile#levelScript}),
 * reproduit d'apres le code du jeu ($51008 a $52158). Le jeu execute chaque image le script
 * du niveau puis celui de l'etape.
 *
 * <p>Un script est une suite d'enregistrements de 8 octets
 * {@code [op] [.] [.] [code] [WORD a] [WORD b]} (octets {@code a0 = +4}, {@code b1 = +7}) :
 * <pre>
 * 02 debut de bloc : +4 minuterie du bloc, +6 point de reprise (decalage, 0 = debut)
 * 03 condition (code) : fausse -> sauter a l'alternative (0A ou 05) ou a la fin du bloc
 * 08 « tant que » (code) : memorise le point de reprise du bloc, puis teste la condition ;
 *    vraie -> corps jusqu'a 09, puis fin du bloc (on reprendra ici a l'image suivante) ;
 *    fausse -> reprise effacee, on continue apres le 09
 * 09 fin du corps d'un 08 : passer au bloc suivant
 * 0A sinon (jusqu'a 04)    05 sinon (jusqu'a la fin du bloc)    04 fin du sinon
 * 07 action (code)         06 fin de bloc                      01 fin du script
 * </pre>
 * Une condition fausse dans un bloc en attente (point de reprise pose) saute a la fin du bloc
 * sans effacer la reprise. Les conditions et actions qui touchent au monde passent par
 * {@link World}.
 */
public final class LevelScript {

    /** Ce que le script voit et modifie du jeu. Cases : rangee * 256 + colonne. */
    public interface World {
        /** Bande murale (octet bas) de la case. */
        int wallStrip(int cell);

        void setWallStrip(int cell, int strip);

        /** Objet d'inventaire en main (0x20 = rien). */
        int itemInHand();

        /**
         * Le joueur porte l'objet dans un emplacement sans l'avoir en main. Ajout du moteur :
         * le jeu ne teste que l'objet en main (condition 2) ; ici une carte d'acces suffit
         * dans l'inventaire.
         */
        default boolean carries(int item) {
            return false;
        }

        /** Objet de la case : null s'il n'y en a pas, sinon vrai s'il est intact. */
        Boolean objectIntact(int cell);

        /** Le joueur a bute cette image sur la porte verrouillee de cette case. */
        boolean touchedLockedDoor(int cell);

        /**
         * Le joueur vient d'ouvrir cette porte en la poussant. Le jeu retient la meme porte
         * $563E8 dans les deux cas et la condition 4 distingue par le bit 0 de +0x3A
         * ($5129C, $512AA) : porte qui s'ouvre (b = 0) ou restee fermee (b = 1).
         */
        default boolean openedDoor(int cell) {
            return false;
        }

        /** Le joueur change d'objet en main ($56890) : met fin a l'attente « immobile » ($5139C). */
        default boolean switchingItem() {
            return false;
        }

        /** Corps incarne, numero 1 = ennemi 0x900. */
        int body();

        int playerCell();

        /** Cap du joueur, 1536 par tour. */
        int playerAngle();

        /** Vrai a l'image ou le joueur entre dans le niveau. */
        boolean levelEntered();

        /** Vrai a l'image ou le joueur actionne un interrupteur. */
        boolean switchUsed();

        /** Dernier objet ramasse (n + 1) ou refuse (-(n + 1)) cette image, 0 sinon. */
        int itemEvent();

        /** Porte de la case : null s'il n'y en a pas. */
        Door door(int cell);

        /** Ennemis encore en vie. */
        int enemiesAlive();

        /** Ennemi dont la case de depart est {@code id} encore en vie. */
        boolean enemyAlive(int id);

        /** Touche « continuer » (Entree) enfoncee ($56998 bit 4). */
        boolean continueHeld();

        void message(int number, int table);

        void damagePlayer(int amount);

        void destroyObject(int cell);

        /** Ordre {@code order} (table $60E50) a l'ennemi dont la case de depart est {@code id}. */
        void commandEnemy(int id, int order);

        /** Ordre a tous les ennemis du corps {@code body} (1 = ennemi 0x900). */
        void commandBody(int body, int order);

        /** Source d'ambiance : le son {@code sound} en boucle sur la case. */
        void startAmbient(int cell, int sound);

        void stopAmbient(int cell);

        void triggerObject(int cell);

        /** Ticks de 50 Hz ecoules depuis l'image precedente. */
        int ticks();

        /** Actions 25 et 26 ($51FF0, $52014) : premier parametre de la courbe d'assombrissement. */
        int shadeStart();

        void setShadeStart(int d0);

        /** Actions 10 et 11 : arreter ou lancer l'animation de l'objet de la case. */
        void animateObject(int cell, boolean run);

        /** Action 18 ($51DA0) : joue le son n de la banque du niveau. */
        void playSound(int sound);

        /** Action 20 ($52188) : piste n du CD audio (musique absente de la publication). */
        void cdTrack(int track);

        /** Point de controle : le jeu sauvegarde la partie (action 23, $51E84). */
        void checkpoint();

        /**
         * Action 7 ($51AEC) : la table d'ombrage du rendu devient l'entree {@code entry} de
         * LevelNN.Alpha (13 : eclairage rouge d'alerte du niveau 02).
         */
        default void setShadeTable(int entry) {
            unsupported(7, 0, entry);
        }

        /**
         * Action 8 ($51B20) : effet au contact (+0x14) de l'objet de la case, ajoute a la
         * sante du joueur qui le frole ($53956) ; 0 coupe une barriere (-80 au niveau 02).
         */
        default void setTouchEffect(int cell, int value) {
            unsupported(8, cell, value);
        }

        /**
         * Action 16 ($51C48) : affiche la minuterie du bloc ({@code value}, 4 chiffres) dans
         * la couleur de la table {@code colour} de LevelNN.Alpha.
         */
        default void showTimer(int value, int colour) {
            unsupported(16, value, colour);
        }

        /** Action 19 ($51DB0) : l'objet en main est retire (comme un objet consomme). */
        default void removeHeldItem() {
            unsupported(19, 0, 0);
        }

        /** Action 27 ($52038) : l'elan du joueur est annule. */
        default void stopPlayer() {
            unsupported(27, 0, 0);
        }

        /** Action non reproduite (journal). */
        void unsupported(int code, int a, int b);
    }

    /** Porte vue par le script. */
    public interface Door {
        boolean locked();

        void setLocked(boolean locked);

        boolean destroyed();

        boolean open();

        void startOpening();

        void startClosing();
    }

    public static final int VARIABLES = 10;

    private final byte[] r;
    private final int[] vars;
    private final long[] longVar;

    /**
     * @param records enregistrements (copies, le script ecrit dans ses blocs)
     * @param vars    les 10 variables globales du jeu ($5638E), partagees entre scripts
     * @param longVar la variable longue ($563A2), tableau d'une case
     */
    public LevelScript(byte[] records, int[] vars, long[] longVar) {
        this.r = records.clone();
        this.vars = vars;
        this.longVar = longVar;
    }

    /** Enregistrements dans leur etat courant (blocs a usage unique, reprises, minuteries). */
    public byte[] state() {
        return r.clone();
    }

    /** Cases dont un script change la bande murale (action 12). */
    public static java.util.Set<Integer> wallCells(byte[] records) {
        java.util.Set<Integer> out = new java.util.HashSet<>();
        for (int o = 0; records != null && o + 8 <= records.length; o += 8) {
            if (records[o] == 7 && records[o + 3] == 12) {
                out.add(Bytes.u16(records, o + 4));
            }
        }
        return out;
    }

    private int op(int pc) {
        return r[pc * 8] & 0xFF;
    }

    private int code(int pc) {
        return r[pc * 8 + 3] & 0xFF;
    }

    private int byteAt(int pc, int k) {
        return r[pc * 8 + k] & 0xFF;
    }

    private int word(int pc, int k) {
        return Bytes.u16(r, pc * 8 + k);
    }

    private short sword(int pc, int k) {
        return (short) Bytes.u16(r, pc * 8 + k);
    }

    private void putWord(int pc, int k, int v) {
        r[pc * 8 + k] = (byte) (v >> 8);
        r[pc * 8 + k + 1] = (byte) v;
    }

    private int records() {
        return r.length / 8;
    }

    /** Une image de script. */
    public void run(World w) {
        int pc = 0;
        int block = 0;
        for (int guard = 0; guard < 100_000 && pc < records(); guard++) {
            switch (op(pc)) {
                case 1 -> {
                    return;
                }
                case 0, 6 -> {                       // vers le prochain bloc
                    while (pc < records() && op(pc) != 2 && op(pc) != 1) {
                        pc++;
                    }
                }
                case 2 -> {
                    block = pc;
                    int resume = word(pc, 6);
                    pc = resume != 0 ? pc + resume / 8 : pc + 1;
                }
                case 3 -> pc = test(w, pc, block) ? pc + 1 : fail(pc, block);
                case 4 -> pc++;
                case 5 -> {                          // fin d'une branche : sauter a la fin du bloc
                    while (op(pc) != 6) {
                        pc++;
                    }
                }
                case 7 -> pc = act(w, pc, block);
                case 8 -> {
                    putWord(block, 6, (pc - block) * 8);
                    pc = test(w, pc, block) ? pc + 1 : fail(pc, block);
                }
                case 9 -> {
                    while (op(pc) != 6) {
                        pc++;
                    }
                    pc++;
                    block = pc;
                }
                case 10 -> {
                    while (op(pc) != 4) {
                        pc++;
                    }
                }
                default -> pc++;
            }
        }
    }

    /** Condition fausse ($517D8). */
    private int fail(int pc, int block) {
        if (word(block, 6) == 0) {
            while (true) {
                pc++;
                int o = op(pc);
                if (o == 10 || o == 5) {
                    return pc + 1;
                }
                if (o == 6) {
                    return pc + 1;
                }
                if (o == 1) {
                    return pc;
                }
            }
        }
        if (op(pc) == 3) {
            while (op(pc) != 6 && op(pc) != 1) {
                pc++;
            }
            return op(pc) == 1 ? pc : pc + 1;
        }
        putWord(block, 6, 0);
        while (op(pc) != 9 && op(pc) != 1) {
            pc++;
        }
        return op(pc) == 1 ? pc : pc + 1;
    }

    private boolean test(World w, int pc, int block) {
        int a = word(pc, 4);
        int b = word(pc, 6);
        int c = code(pc);
        switch (c) {
            case 1 -> {                                      // texture de mur
                boolean eq = (w.wallStrip(a) & 0xFF) == byteAt(pc, 6);
                return byteAt(pc, 7) == 0 ? eq : !eq;
            }
            case 2 -> {                                      // objet en main
                boolean eq = w.itemInHand() == b || w.carries(b);
                return byteAt(pc, 4) == 0 ? eq : !eq;
            }
            case 3 -> {                                      // objet de la case
                Boolean intact = w.objectIntact(a);
                if (b == 1) {
                    return intact != null && intact;
                }
                if (b == 2) {
                    return intact != null && intact;
                }
                return intact == null || !intact;
            }
            case 4 -> {
                return b != 0 ? w.touchedLockedDoor(a) : w.openedDoor(a);
            }
            case 5 -> {                                      // corps incarne
                boolean eq = w.body() == b;
                return byteAt(pc, 4) == 0 ? eq : !eq;
            }
            case 6, 7 -> {                                   // joueur pres d'une case
                int p = w.playerCell();
                boolean near = Math.abs((p >> 8) - (a >> 8)) <= byteAt(pc, 7)
                        && Math.abs((p & 0xFF) - (a & 0xFF)) <= b;
                return c == 6 ? near : !near;
            }
            case 8 -> {
                return sword(block, 4) >= 0;                 // minuterie du bloc
            }
            case 9 -> {                                      // joueur immobile (cache-cache)
                if (b == 0) {
                    putWord(pc, 4, w.playerCell());
                    putWord(pc, 6, Math.max(1, w.playerAngle()));
                }
                int da = Math.abs(w.playerAngle() - word(pc, 6));
                int p = w.playerCell();
                int q = word(pc, 4);
                if (da <= 0x100 && !w.switchingItem() && Math.abs((p >> 8) - (q >> 8)) <= 4 && Math.abs((p & 0xFF) - (q & 0xFF)) <= 4) {
                    return true;
                }
                putWord(pc, 6, 0);
                return false;
            }
            case 10 -> {
                return w.levelEntered();
            }
            case 11 -> {                                     // objet ramasse ou refuse
                int e = w.itemEvent();
                if (e == 0 || Math.abs(e) - 1 != a) {
                    return false;
                }
                return b != 0 ? e < 0 : e > 0;
            }
            case 12 -> {                                     // etat d'une porte
                Door d = w.door(a);
                if (d == null) {
                    return false;
                }
                return switch (b) {
                    case 1 -> !d.destroyed();
                    case 2, 5 -> d.open();
                    case 3 -> d.locked();
                    case 4 -> !d.locked();
                    case 6 -> !d.open();
                    default -> d.destroyed();
                };
            }
            case 13 -> {
                return w.switchUsed();
            }
            case 14 -> {
                return b == 0 ? w.enemiesAlive() > 0 : w.enemiesAlive() == 0;
            }
            case 15 -> {
                return b == 0 ? w.enemyAlive(a) : !w.enemyAlive(a);
            }
            case 16 -> {                                     // attendre Entree pressee puis relachee
                boolean held = w.continueHeld();
                if (b != 0) {
                    if (held) {
                        return true;
                    }
                    putWord(pc, 6, 0);
                    return false;
                }
                if (held) {
                    putWord(pc, 6, 1);
                }
                return true;
            }
            case 17 -> {
                return w.continueHeld();
            }
            case 18 -> {                                     // $517D8 : la routine d'echec elle-meme
                return false;
            }
            default -> {
                if (c >= 48 && c <= 57) {                     // variables : =, >, <
                    int v = vars[c - 48];
                    int k = byteAt(pc, 4);
                    int x = sword(pc, 6);
                    return k == 1 ? v > x : k == 2 ? v < x : v == x;
                }
                if (c == 58) {
                    return longVar[0] == (Bytes.s32(r, pc * 8 + 4) & 0xFFFFFFFFL);
                }
                return false;
            }
        }
    }

    private int act(World w, int pc, int block) {
        int a = word(pc, 4);
        int b = sword(pc, 6);
        int c = code(pc);
        switch (c) {
            case 1 -> withDoor(w, a, d -> d.setLocked(false));
            case 2 -> withDoor(w, a, d -> d.setLocked(true));
            case 3 -> withDoor(w, a, Door::startOpening);
            case 4 -> withDoor(w, a, Door::startClosing);
            case 5 -> w.message(a, b);
            case 6 -> {                                      // bloc a usage unique
                int q = pc + 1;
                while (op(q) != 2 && op(q) != 1) {
                    q++;
                }
                putWord(block, 6, (q - block) * 8);
            }
            case 9 -> w.destroyObject(a);
            case 17 -> w.commandEnemy(a, b);
            case 24 -> w.commandBody(a, b);
            case 21 -> w.startAmbient(a, b & 0xFF);
            case 23 -> w.checkpoint();
            case 18 -> w.playSound(b & 0xFF);
            case 20 -> w.cdTrack(b);
            case 22 -> w.stopAmbient(a);
            case 11 -> w.animateObject(a, true);
            case 10 -> w.animateObject(a, false);
            case 25 -> w.setShadeStart(Bytes.s32(r, pc * 8 + 4));
            case 26 -> w.setShadeStart(w.shadeStart() + Bytes.s32(r, pc * 8 + 4) * w.ticks());
            case 12 -> w.setWallStrip(a, byteAt(pc, 7));
            case 13 -> w.damagePlayer(b);
            case 14 -> putWord(block, 4, b);
            case 15 -> putWord(block, 4, sword(block, 4) + b * w.ticks());
            case 7 -> w.setShadeTable(b);
            case 8 -> w.setTouchEffect(a, b);
            case 16 -> w.showTimer(word(block, 4), b);
            case 19 -> w.removeHeldItem();
            case 27 -> w.stopPlayer();
            default -> {
                if (c >= 48 && c <= 57) {
                    vars[c - 48] = b;
                } else if (c == 58) {
                    longVar[0] = Bytes.s32(r, pc * 8 + 4) & 0xFFFFFFFFL;
                } else if (c >= 64 && c <= 73) {
                    vars[c - 64] += b;
                } else {
                    w.unsupported(c, a, b);
                }
            }
        }
        return pc + 1;
    }

    private static void withDoor(World w, int cell, java.util.function.Consumer<Door> f) {
        Door d = w.door(cell);
        if (d != null) {
            f.accept(d);
        }
    }
}
