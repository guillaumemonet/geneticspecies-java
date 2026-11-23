package fov.gs.jme;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import fov.gs.data.LevelMap;
import fov.gs.data.ObjectFrames;
import java.util.List;
import java.util.Random;

/**
 * IA des ennemis du jeu d'origine (boucle $57A32, un tick de 1/50 s par passage) : etats
 * +0x36, bits +0x24, ordres de la table $60E50, graphe de chemins de la carte. Positions en
 * cases, angles en unites du jeu (0x600 par tour), vitesses de la fiche en unites (64 par
 * case) pour deux ticks.
 */
final class EnemyBrain {

    /** Bits de +0x24. */
    static final int MOVE = 0x01;
    static final int ATTACK = 0x02;
    static final int HEAR = 0x04;
    static final int COMBAT = 0x08;
    static final int FLEE = 0x10;
    static final int GUARD = 0x20;
    static final int SAW = 0x40;
    static final int TURNING = 0x80;

    /** Poses (rangee d'images, bits 3-5 de l'image) : tir 0x20, touche 0x28, etourdi 0x30. */
    static final int POSE_FIRE = 4;
    static final int POSE_HIT = 5;
    static final int POSE_STUN = 6;

    static final int FULL_TURN = 0x600;

    /** Ce que l'IA voit et fait dans la scene. */
    interface World {
        LevelMap map();

        Vector3f player();

        /** Case franchissable par un ennemi (mur, porte fermee, objet solide). */
        boolean walkable(int x, int z);

        /** Rien de bloquant entre les deux points (murs, portes fermees). */
        boolean lineOfSight(Vector3f a, Vector3f b);

        /** Tire un projectile de l'arme de l'ennemi dans la direction donnee ; faux sinon. */
        boolean fire(LevelScene.EnemyActor a, Vector3f dir);

        void sound(LevelScene.EnemyActor a, ObjectFrames.SoundEvent event);

        /** Ouvre la porte non verrouillee de la case si elle est fermee ; vrai s'il y en a une. */
        boolean openDoorAt(int cell);

        /** L'ennemi meurt (ordre 3 d'un script). */
        void kill(LevelScene.EnemyActor a);
    }

    private final World w;
    private final Random rng = new Random();

    EnemyBrain(World w) {
        this.w = w;
    }

    // ------------------------------------------------------------------ outils

    /** Aleatoire signe 16 bits ($58E78) : « > 0x5000 » ~ 17 %, « < 0x3000 » ~ 69 %. */
    private int rand() {
        return (short) rng.nextInt(0x10000);
    }

    static int angle(float dx, float dz) {
        return Math.floorMod(Math.round(FastMath.atan2(dz, dx) * FULL_TURN / FastMath.TWO_PI), FULL_TURN);
    }

    static Vector3f direction(int angle) {
        float t = angle * FastMath.TWO_PI / FULL_TURN;
        return new Vector3f(FastMath.cos(t), 0, FastMath.sin(t));
    }

    private static int cellOf(float x, float z) {
        return (int) Math.floor(z) << 8 | (int) Math.floor(x);
    }

    private static int cellOf(Vector3f v) {
        return cellOf(v.x, v.z);
    }

    private static float cx(int cell) {
        return (cell & 0xFF) + 0.5f;
    }

    private static float cz(int cell) {
        return (cell >> 8) + 0.5f;
    }

    /** Distance en unites du jeu (64 par case). */
    private static float units(float cells) {
        return cells * LevelMap.CELL_UNITS;
    }

    private float distToPlayer(LevelScene.EnemyActor a) {
        Vector3f p = w.player();
        return units(FastMath.sqrt(FastMath.sqr(p.x - a.center.x) + FastMath.sqr(p.z - a.center.z)));
    }

    private int angleToPlayer(LevelScene.EnemyActor a) {
        Vector3f p = w.player();
        return angle(p.x - a.center.x, p.z - a.center.z);
    }

    /** Portee de tir : vitesse x duree du projectile / 2, en unites ($58138). */
    private static float range(LevelScene.EnemyActor a) {
        return a.weapon == null ? 0 : a.weapon.speed() * a.weapon.lifetime() / 2f;
    }

    // ------------------------------------------------------------------ vue

    /** $58BF0 : meme zone de graphe (un noeud commun) et rien entre le joueur et l'ennemi. */
    private boolean sees(LevelScene.EnemyActor a) {
        LevelMap m = w.map();
        Vector3f p = w.player();
        int zp = m.zone((int) Math.floor(p.x), (int) Math.floor(p.z));
        int ze = m.zone((int) Math.floor(a.center.x), (int) Math.floor(a.center.z));
        if (zp != 0 && ze != 0 && zp != ze) {
            List<Integer> np = m.zoneNodes(zp);
            boolean common = false;
            for (int n : m.zoneNodes(ze)) {
                if (np.contains(n)) {
                    common = true;
                    break;
                }
            }
            if (!common) {
                return false;
            }
        }
        return w.lineOfSight(a.center, p);
    }

    /** Champ de vision : demi-plan devant le cap ($58BB0, produit avec $541E4). */
    private boolean inFront(LevelScene.EnemyActor a) {
        Vector3f p = w.player();
        Vector3f f = direction(a.heading);
        return f.x * (p.x - a.center.x) + f.z * (p.z - a.center.z) >= 0;
    }

    private boolean seesInFront(LevelScene.EnemyActor a) {
        return inFront(a) && sees(a);
    }

    // ------------------------------------------------------------------ ordres

    /** Ordre de la table $60E50 (scripts, et transitions internes). */
    void order(LevelScene.EnemyActor a, int order) {
        switch (order) {
            case 0 -> {
                a.bits = a.bits | MOVE | ATTACK | HEAR;
                a.bits &= ~(COMBAT | GUARD | SAW);
                a.state = 0;
            }
            case 10 -> {
                a.bits = (a.bits & ~(ATTACK | GUARD)) | MOVE | HEAR;
                a.state = 0;
            }
            case 11 -> {
                a.bits = (a.bits & ~(MOVE | ATTACK)) | HEAR;
                a.state = 0;
            }
            case 12 -> {
                a.bits = (a.bits & ~(MOVE | GUARD)) | ATTACK | HEAR;
                a.state = 0;
            }
            case 1, 2 -> {
                if ((a.bits & GUARD) == 0) {
                    a.bits = (a.bits | MOVE | ATTACK) & ~HEAR;
                }
                a.state = order;
                a.hitCount = a.hitDuration;
                a.pose = order == 1 ? POSE_HIT : POSE_STUN;
            }
            case 3 -> w.kill(a);                         // $57AC0 : l'etat 3 est la mort
            case 4, 5 -> {
                if ((a.bits & GUARD) != 0) {
                    order(a, 9);
                    return;
                }
                a.bits = (a.bits | MOVE | ATTACK) & ~HEAR;
                if (order == 4) {
                    a.bits &= ~TURNING;
                }
                a.state = order;
            }
            case 6 -> {
                a.bits = (a.bits | MOVE | ATTACK | COMBAT) & ~(HEAR | GUARD | FLEE);
                a.state = 6;
            }
            case 7 -> {
                a.bits = (a.bits | MOVE | ATTACK | FLEE) & ~(HEAR | GUARD | COMBAT);
                a.state = 7;
            }
            case 8 -> a.state = 8;
            case 9 -> {
                a.bits = (a.bits | ATTACK | GUARD) & ~(MOVE | HEAR);
                a.state = 9;
                a.fireT = a.firePeriod;
            }
            default -> {
            }
        }
    }

    private void attackOrder(LevelScene.EnemyActor a) {
        order(a, (a.bits & SAW) != 0 ? 5 : 4);
    }

    // ------------------------------------------------------------------ graphe

    private int nodeCell(int n) {
        return w.map().nodeCell(n);
    }

    /** Premiere mise en place : noeud de graphe le plus proche dans la zone de depart. */
    void init(LevelScene.EnemyActor a) {
        int n = nearestNode(cellOf(a.center));
        a.node = n;
        a.next = n;
        a.dest = n;
        a.nextCell = n > 0 ? nodeCell(n) : cellOf(a.center);
        a.destCell = a.nextCell;
        a.tx = cx(a.nextCell);
        a.tz = cz(a.nextCell);
        a.memDir = -1;
        a.shoutT = -1;
        a.fireT = -1;
    }

    /** Noeud de la zone de la case le plus proche (distance de Manhattan) ($581D8, $58D2A). */
    private int nearestNode(int cell) {
        LevelMap m = w.map();
        int[] around = {0, -1, 1, -0x100, 0x100};
        List<Integer> nodes = List.of();
        for (int o : around) {
            int c = cell + o;
            int z = m.zone(c & 0xFF, c >> 8);
            if (z != 0) {
                nodes = m.zoneNodes(z);
                if (!nodes.isEmpty()) {
                    break;
                }
            }
        }
        int best = 0;
        int bestD = Integer.MAX_VALUE;
        for (int n : nodes) {
            int nc = nodeCell(n);
            if (nc < 0) {
                continue;
            }
            int d = Math.abs((nc & 0xFF) - (cell & 0xFF)) + Math.abs((nc >> 8) - (cell >> 8));
            if (d < bestD) {
                bestD = d;
                best = n;
            }
        }
        return best;
    }

    /** $58688 : aller au noeud {@code d}. */
    void goToNode(LevelScene.EnemyActor a, int d) {
        if (d <= 0 || nodeCell(d) < 0) {
            return;
        }
        a.dest = d;
        a.destCell = nodeCell(d);
        if (cellOf(a.center) == a.nextCell) {
            a.node = a.next;
        }
        int hop = a.node == d ? d : w.map().nextHop(d, a.node);
        if (hop > 0 && nodeCell(hop) >= 0) {
            a.next = hop;
            a.nextCell = nodeCell(hop);
            a.tx = cx(a.nextCell);
            a.tz = cz(a.nextCell);
        }
    }

    /** $58598 : destination au hasard (8 essais). */
    private void randomDest(LevelScene.EnemyActor a) {
        a.memDir = -1;
        a.shoutT = 0;
        int count = w.map().nodeCount();
        for (int i = 0; i < 8 && count > 0; i++) {
            int n = 1 + rng.nextInt(count);
            if (n == a.next || n == a.dest) {
                continue;
            }
            a.dest = n;
            a.destCell = nodeCell(n);
            int hop = w.map().nextHop(n, a.node);
            if (hop > 0 && nodeCell(hop) >= 0) {
                a.next = hop;
                a.nextCell = nodeCell(hop);
                a.tx = cx(a.nextCell);
                a.tz = cz(a.nextCell);
                return;
            }
        }
    }

    /** $58620 : saut suivant vers la destination. */
    private void advance(LevelScene.EnemyActor a) {
        a.node = a.next;
        int hop = w.map().nextHop(a.dest, a.node);
        if (hop > 0 && nodeCell(hop) >= 0) {
            a.next = hop;
            a.nextCell = nodeCell(hop);
            a.tx = cx(a.nextCell);
            a.tz = cz(a.nextCell);
            return;
        }
        randomDest(a);
    }

    /** Noeud de la zone courante dont la direction s'ecarte le moins de {@code dir} (<= 0x1E0). */
    private int nodeToward(LevelScene.EnemyActor a, int dir, int exclude1, int exclude2) {
        LevelMap m = w.map();
        int z = m.zone((int) Math.floor(a.center.x), (int) Math.floor(a.center.z));
        int best = 0;
        int bestDiff = 0x1E0 + 1;
        for (int n : m.zoneNodes(z)) {
            if (n == exclude1 || n == exclude2 || nodeCell(n) < 0) {
                continue;
            }
            int c = nodeCell(n);
            int diff = Math.abs(angle(cx(c) - a.center.x, cz(c) - a.center.z) - dir);   // sans modulo, comme le jeu
            if (diff <= 0x1E0 && diff < bestDiff) {
                bestDiff = diff;
                best = n;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ deplacement

    /**
     * Pas vers (tx, tz) a la vitesse de la fiche ($583B8 / $584A8 : vitesse / 2 unites par
     * tick), avec glissement le long des murs ($58E98) ; faux si l'ennemi est bloque.
     */
    private boolean step(LevelScene.EnemyActor a, int speed) {
        float dx = a.tx - a.center.x;
        float dz = a.tz - a.center.z;
        float d = FastMath.sqrt(dx * dx + dz * dz);
        if (d < 1e-4f) {
            return false;
        }
        a.heading = angle(dx, dz);
        float s = Math.min(d, speed / 2f / LevelMap.CELL_UNITS);
        float nx = a.center.x + dx / d * s;
        float nz = a.center.z + dz / d * s;
        int oldCell = cellOf(a.center);
        float m = 0.3f;
        if (canStand(nx, nz, m)) {
            a.center.x = nx;
            a.center.z = nz;
        } else if (canStand(nx, a.center.z, m)) {
            a.center.x = nx;
        } else if (canStand(a.center.x, nz, m)) {
            a.center.z = nz;
        } else {
            return false;
        }
        if (cellOf(a.center) != oldCell) {
            a.walkStep = (a.walkStep + 1) & 3;          // le pas avance a chaque case ($57E08)
        }
        a.moving = true;
        return true;
    }

    private boolean canStand(float x, float z, float m) {
        return w.walkable((int) Math.floor(x), (int) Math.floor(z))
                && w.walkable((int) Math.floor(x + m), (int) Math.floor(z))
                && w.walkable((int) Math.floor(x - m), (int) Math.floor(z))
                && w.walkable((int) Math.floor(x), (int) Math.floor(z + m))
                && w.walkable((int) Math.floor(x), (int) Math.floor(z - m));
    }

    // ------------------------------------------------------------------ tick

    void tick(LevelScene.EnemyActor a) {
        a.moving = false;
        switch (a.state) {
            case 0 -> normal(a);
            case 1 -> {                                  // touche ($57A7E)
                if (--a.hitCount < 0) {
                    a.pose = -1;
                    attackOrder(a);
                }
            }
            case 2 -> {                                  // etourdi ($57AA0)
                if (a.energy < 0) {
                    a.energy++;
                } else {
                    a.pose = -1;
                    attackOrder(a);
                }
            }
            case 4 -> turn(a);
            case 5 -> decide(a);
            case 6 -> combat(a);
            case 7 -> flee(a);
            case 8 -> arrived(a);
            case 9 -> guard(a);
            default -> {
            }
        }
    }

    /** Etat 0 ($57CA8) : errance par le graphe, attaque des que le joueur est vu devant. */
    private void normal(LevelScene.EnemyActor a) {
        if ((a.bits & MOVE) != 0) {
            if (cellOf(a.center) == a.nextCell) {
                order(a, 8);
                return;
            }
            float ox = a.center.x;
            float oz = a.center.z;
            int oh = a.heading;
            int ow = a.walkStep;
            boolean moved = step(a, a.walk);
            if ((a.bits & ATTACK) != 0 && seesInFront(a)) {
                a.center.x = ox;                         // le pas n'est pas applique ce tick
                a.center.z = oz;
                a.heading = oh;
                a.walkStep = ow;
                a.moving = false;
                attackOrder(a);
                return;
            }
            if (!moved) {
                order(a, 8);
            }
        } else if ((a.bits & ATTACK) != 0 && seesInFront(a)) {
            attackOrder(a);
        }
    }

    /** Etat 4 ($57F10) : se tourner vers le joueur (ou le bruit) en +0x64 ticks. */
    private void turn(LevelScene.EnemyActor a) {
        if ((a.bits & TURNING) == 0) {
            float tx;
            float tz;
            if (sees(a)) {
                goToNode(a, nearestNode(cellOf(w.player())));   // $581D8
                a.bits |= SAW;
                tx = w.player().x;
                tz = w.player().z;
            } else {
                tx = cx(a.destCell);
                tz = cz(a.destCell);
            }
            int d7 = angle(tx - a.center.x, tz - a.center.z);
            a.memDir = d7;
            int diff = d7 - a.heading;
            if (diff > FULL_TURN / 2) {
                diff -= FULL_TURN;
            } else if (diff < -FULL_TURN / 2) {
                diff += FULL_TURN;
            }
            int ticks = Math.max(1, a.turnTicks);
            a.turnStep = diff / ticks;
            a.turnRest = diff - a.turnStep * ticks;
            a.turnCount = 0;
            a.bits |= TURNING;
            return;
        }
        if (a.turnCount < a.turnTicks) {
            a.turnCount++;
            a.heading = Math.floorMod(a.heading + a.turnStep + (a.turnCount == a.turnTicks ? a.turnRest : 0), FULL_TURN);
            return;
        }
        a.bits &= ~TURNING;
        order(a, 5);
    }

    /** Etat 5 ($57FE0) : combattre ou fuir, selon les degats subis et le courage (+0x38). */
    private void decide(LevelScene.EnemyActor a) {
        int taken = Math.max(0, a.maxHp - a.hp);
        int d4 = taken * 256 / Math.max(1, a.maxHp) - a.courage;
        boolean fight;
        if (d4 < -0x20) {
            fight = true;
        } else if (d4 < 0x20) {
            fight = rand() <= 0x5000;
        } else if (d4 < 0x64) {
            fight = rand() > 0x5000;
        } else {
            fight = false;
        }
        if (fight) {
            startCombat(a);
        } else {
            if ((a.bits & SAW) != 0 && a.shoutT < 0) {
                a.shoutT = 40;
                w.sound(a, ObjectFrames.SoundEvent.OPEN);      // son 4 : peur
            }
            order(a, 7);
            chooseRefuge(a);
        }
    }

    /** COMBAT ($58016). */
    private void startCombat(LevelScene.EnemyActor a) {
        a.fireT = a.weapon == null ? 0 : a.weapon.delay();
        if ((a.bits & SAW) != 0) {
            order(a, 6);
            if (a.shoutT < 0) {
                w.sound(a, ObjectFrames.CRY);                   // son 5 : cri
            }
            a.shoutT = 40;
        } else {
            order(a, 0);
        }
    }

    /** Etat 6 ($58088). */
    private void combat(LevelScene.EnemyActor a) {
        if (a.approachT != 0) {
            if (--a.approachT == 0) {
                shoot(a);
            } else {
                approach(a);
            }
            return;
        }
        if (fireCountdown(a)) {
            return;
        }
        if (a.weapon == null || !inFront(a) || !sees(a)) {
            lost(a);
            return;
        }
        float d = distToPlayer(a);
        if (d >= range(a)) {
            approach(a);
        } else if (d < 0x300 || rand() < 0x3000) {
            shoot(a);
        } else {
            a.approachT = (((int) (d - 0x300) / Math.max(1, a.walk)) & rand() & 0x7FFF) + 15;
        }
    }

    /** Decompte de tir (+0x4C) ; la pose de tir s'efface au bout de 6 ticks. Vrai si en cours. */
    private boolean fireCountdown(LevelScene.EnemyActor a) {
        if (a.fireT < 0) {
            return false;
        }
        a.fireT--;
        if (a.pose == POSE_FIRE && a.firePeriod - a.fireT - 6 >= 0) {
            a.pose = -1;
        }
        return true;
    }

    private void shoot(LevelScene.EnemyActor a) {
        a.pose = POSE_FIRE;
        int dir = angleToPlayer(a);
        if (a.spread > 0) {
            dir += Math.floorMod(rand(), a.spread) - a.spread / 2;
        }
        a.heading = Math.floorMod(dir, FULL_TURN);
        if (w.fire(a, direction(a.heading))) {
            a.fireT = a.firePeriod;
        }
        a.shoutT = 40;
    }

    private void approach(LevelScene.EnemyActor a) {
        a.shoutT = 40;
        if (cellOf(a.center) == a.nextCell) {
            order(a, 8);
            return;
        }
        if (!step(a, a.run)) {
            order(a, 8);
        }
    }

    /** PERDU ($58198). */
    private void lost(LevelScene.EnemyActor a) {
        if (cellOf(a.center) == a.nextCell) {
            order(a, 8);
            return;
        }
        boolean moved = step(a, a.run);
        if (!sees(a)) {
            if (--a.shoutT < 0) {
                order(a, 0);
                return;
            }
        } else {
            goToNode(a, nearestNode(cellOf(w.player())));
        }
        if (!moved) {
            order(a, 8);
        }
    }

    /** Etat 7 ($57E88) : fuite de noeud en noeud, a l'oppose du joueur. */
    private void flee(LevelScene.EnemyActor a) {
        if (cellOf(a.center) != a.destCell) {
            if (!step(a, a.run)) {
                order(a, 8);
            }
            return;
        }
        chooseRefuge(a);
    }

    private void chooseRefuge(LevelScene.EnemyActor a) {
        a.memDir = Math.floorMod(angleToPlayer(a) + FULL_TURN / 2, FULL_TURN);
        int n = nodeToward(a, a.memDir, a.dest, -1);
        if (n == 0) {
            startCombat(a);                              // accule : il se bat
            return;
        }
        a.dest = n;
        a.next = n;
        a.destCell = nodeCell(n);
        a.nextCell = a.destCell;
        a.tx = cx(a.destCell);
        a.tz = cz(a.destCell);
    }

    /** Etat 8 ($57B60) : arrive au saut, ou bloque. */
    private void arrived(LevelScene.EnemyActor a) {
        int cell = cellOf(a.center);
        if ((a.bits & FLEE) != 0 || cell != a.nextCell) {
            // porte deux cases devant, selon le quadrant du cap ($57BD8)
            int q = ((a.heading + 0xC0) / 0x180) & 3;
            int[] ahead = {2, 0x200, -2, -0x200};
            if (!w.openDoorAt(cell + ahead[q])) {
                if ((a.bits & FLEE) != 0) {
                    order(a, 6);
                    return;
                }
                randomDest(a);
            }
        } else if (cell != a.destCell) {
            advance(a);
        } else {
            patch(a);
        }
        if ((a.bits & FLEE) != 0) {
            order(a, 7);
        } else if ((a.bits & COMBAT) != 0) {
            order(a, 6);
        } else {
            order(a, 0);
        }
    }

    /** Regle du « patch » ($57B82) : suivre la direction du joueur, puis explorer. */
    private void patch(LevelScene.EnemyActor a) {
        if (a.memDir >= 0) {
            int n = nodeToward(a, a.memDir, a.dest, a.node);
            if (n != 0) {
                goToNode(a, n);
                return;
            }
            a.memDir = -1;
        }
        LevelMap m = w.map();
        int z = m.zone((int) Math.floor(a.center.x), (int) Math.floor(a.center.z));
        for (int n : m.zoneNodes(z)) {
            if (n != a.dest && n != a.node && nodeCell(n) >= 0) {
                goToNode(a, n);
                return;
            }
        }
        a.bits &= ~SAW;
        a.node = a.next;
        randomDest(a);
    }

    /** Etat 9 ($57D20) : garde immobile qui tire a vue. */
    private void guard(LevelScene.EnemyActor a) {
        if (fireCountdown(a)) {
            return;
        }
        if ((a.bits & ATTACK) != 0 && sees(a)) {
            if (a.shoutT != 0) {
                w.sound(a, ObjectFrames.CRY);
                a.shoutT = 40;
            }
            a.heading = angleToPlayer(a);
            if (a.weapon != null && distToPlayer(a) < range(a)) {
                shoot(a);
            }
        }
    }

    // ------------------------------------------------------------------ coups et bruit

    /**
     * Coup recu ($579D0) : energie -= choc, degats cumules ; mort si les degats atteignent la
     * resistance ; sinon bruit, et etourdi (energie < 0) ou pose « touche ».
     */
    void hit(LevelScene.EnemyActor a, int damage, int shock) {
        a.energy -= shock;
        a.hp -= damage;
        if (a.hp <= 0) {
            return;                                      // la scene detruit l'ennemi
        }
        if (a.noise > 0) {
            noise(a.center, a.noise);
        }
        if (a.energy < 0) {
            if (a.state != 2) {
                w.sound(a, ObjectFrames.SoundEvent.HIT);
                order(a, 2);
            }
        } else {
            w.sound(a, ObjectFrames.SoundEvent.HIT);
            order(a, 1);
        }
    }

    /** Ennemis du jeu entendus par le bruit, fixes par la scene. */
    private List<LevelScene.EnemyActor> listeners = List.of();

    void setListeners(List<LevelScene.EnemyActor> l) {
        listeners = l;
    }

    /**
     * Bruit ($58D18) : dans un carre de {@code radius} cases centre sur la source, chaque
     * creature qui ecoute (bit 2 de +0x24, etat 0) passe a l'attaque et va au noeud de la
     * zone de la source le plus proche.
     */
    void noise(Vector3f source, int radius) {
        int target = nearestNode(cellOf(source));
        float half = radius / 2f;
        for (LevelScene.EnemyActor e : listeners) {
            if (!e.alive() || (e.bits & HEAR) == 0) {
                continue;
            }
            if (Math.abs(e.center.x - source.x) <= half && Math.abs(e.center.z - source.z) <= half) {
                attackOrder(e);
                if (target > 0) {
                    goToNode(e, target);
                }
            }
        }
    }
}
