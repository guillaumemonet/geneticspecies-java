package fov.gs.jme;

import com.jme3.bullet.PhysicsSpace;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape;
import com.jme3.bullet.collision.shapes.CompoundCollisionShape;
import com.jme3.bullet.objects.PhysicsCharacter;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.math.Vector3f;
import fov.gs.data.LevelMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collisions du niveau dans le moteur physique de jME (Bullet) : le joueur est un
 * personnage physique (capsule) qui glisse le long des murs.
 * <ul>
 * <li>decor fixe : une boite par case infranchissable de la grille (murs et cases de marge
 * 0x0800) bordant une case libre, regroupees par blocs de 32 x 32 cases ;</li>
 * <li>obstacles qui changent : cases des portes fermees et des objets solides, une boite
 * par case, ajoutees ou retirees quand la scene change ;</li>
 * <li>ennemis : capsules cinematiques deplacees a chaque image.</li>
 * </ul>
 * La grille de la scene reste la reference des regles du jeu (ennemis, projectiles) ; la
 * physique ne sert qu'a deplacer le joueur.
 */
final class PhysicsLevel {

    private static final int CHUNK = 32;
    private static final float HALF_HEIGHT = LevelScene.WALL_HEIGHT / 2f;

    private final PhysicsSpace space;
    private final List<PhysicsRigidBody> statics = new ArrayList<>();
    private final Map<Integer, PhysicsRigidBody> dynamicCells = new HashMap<>();
    private final Map<LevelScene.EnemyActor, PhysicsRigidBody> enemyBodies = new HashMap<>();
    private final PhysicsCharacter player;
    private LevelScene scene;
    private final float radius;
    private final Vector3f lastPlaced = new Vector3f(Float.NaN, 0, 0);

    PhysicsLevel(PhysicsSpace space, float radius) {
        this.space = space;
        this.radius = radius;
        space.setGravity(Vector3f.ZERO);
        // capsule debout : rayon du joueur, hauteur sous le plafond
        player = new PhysicsCharacter(new CapsuleCollisionShape(radius, LevelScene.WALL_HEIGHT * 0.5f), 0.05f);
        player.setGravity(0);
        player.setFallSpeed(0);
        player.setJumpSpeed(0);
        space.add(player);
    }

    /** Nouveau niveau : decor fixe reconstruit, obstacles vides. */
    void setScene(LevelScene s) {
        scene = s;
        for (PhysicsRigidBody b : statics) {
            space.remove(b);
        }
        statics.clear();
        for (PhysicsRigidBody b : dynamicCells.values()) {
            space.remove(b);
        }
        dynamicCells.clear();
        for (PhysicsRigidBody b : enemyBodies.values()) {
            space.remove(b);
        }
        enemyBodies.clear();
        LevelMap m = s.levelMap();
        BoxCollisionShape cell = new BoxCollisionShape(new Vector3f(0.5f, HALF_HEIGHT, 0.5f));
        for (int cz = 0; cz < LevelMap.HEIGHT; cz += CHUNK) {
            for (int cx = 0; cx < LevelMap.WIDTH; cx += CHUNK) {
                CompoundCollisionShape shape = new CompoundCollisionShape();
                int n = 0;
                for (int z = cz; z < cz + CHUNK; z++) {
                    for (int x = cx; x < cx + CHUNK; x++) {
                        if (!m.isWalkable(x, z) && bordersFree(m, x, z)) {
                            shape.addChildShape(cell, new Vector3f(x + 0.5f, HALF_HEIGHT, z + 0.5f));
                            n++;
                        }
                    }
                }
                if (n > 0) {
                    PhysicsRigidBody body = new PhysicsRigidBody(shape, 0);
                    space.add(body);
                    statics.add(body);
                }
            }
        }
        lastPlaced.set(Float.NaN, 0, 0);
    }

    private static boolean bordersFree(LevelMap m, int x, int z) {
        int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : nb) {
            int nx = x + d[0];
            int nz = z + d[1];
            if (nx >= 0 && nz >= 0 && nx < LevelMap.WIDTH && nz < LevelMap.HEIGHT && m.isWalkable(nx, nz)) {
                return true;
            }
        }
        return false;
    }

    /** Obstacles qui changent (portes, objets solides) et ennemis, a chaque image. */
    void sync() {
        if (scene == null) {
            return;
        }
        Set<Integer> now = scene.dynamicBlockedCells();
        for (java.util.Iterator<Map.Entry<Integer, PhysicsRigidBody>> it = dynamicCells.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, PhysicsRigidBody> e = it.next();
            if (!now.contains(e.getKey())) {
                space.remove(e.getValue());
                it.remove();
            }
        }
        for (int key : now) {
            if (!dynamicCells.containsKey(key)) {
                PhysicsRigidBody b = new PhysicsRigidBody(new BoxCollisionShape(new Vector3f(0.5f, HALF_HEIGHT, 0.5f)), 0);
                b.setPhysicsLocation(new Vector3f(key % LevelMap.WIDTH + 0.5f, HALF_HEIGHT, key / LevelMap.WIDTH + 0.5f));
                space.add(b);
                dynamicCells.put(key, b);
            }
        }
        Set<LevelScene.EnemyActor> seen = new HashSet<>();
        for (LevelScene.EnemyActor e : scene.livingEnemies()) {
            seen.add(e);
            PhysicsRigidBody b = enemyBodies.computeIfAbsent(e, k -> {
                PhysicsRigidBody r = new PhysicsRigidBody(new CapsuleCollisionShape(0.3f, LevelScene.WALL_HEIGHT * 0.5f), 0);
                r.setKinematic(true);
                space.add(r);
                return r;
            });
            Vector3f p = e.pivot.getLocalTranslation();
            b.setPhysicsLocation(new Vector3f(p.x, HALF_HEIGHT, p.z));
        }
        for (java.util.Iterator<Map.Entry<LevelScene.EnemyActor, PhysicsRigidBody>> it = enemyBodies.entrySet().iterator(); it.hasNext();) {
            Map.Entry<LevelScene.EnemyActor, PhysicsRigidBody> e = it.next();
            if (!seen.contains(e.getKey())) {
                space.remove(e.getValue());
                it.remove();
            }
        }
    }

    /**
     * Le joueur se deplace de {@code move} (cases) pendant ce pas ; renvoie sa nouvelle
     * position au sol. Si la camera a ete deplacee par le jeu (depart, ascenseur, prise
     * de corps, chargement), le personnage y est d'abord replace.
     */
    void walk(Vector3f camPos, Vector3f velocity) {
        // deplacement par pas de la simulation physique (60 Hz)
        player.setWalkDirection(velocity.mult(1f / 60f));
    }

    /** Place le personnage (le jeu a deplace la camera : depart, ascenseur, chargement...). */
    void teleport(Vector3f p) {
        player.setPhysicsLocation(new Vector3f(p.x, HALF_HEIGHT, p.z));
        player.setWalkDirection(Vector3f.ZERO);
    }

    /** Position du personnage apres la simulation (pour la camera). */
    Vector3f position() {
        return player.getPhysicsLocation();
    }

    void stop() {
        player.setWalkDirection(Vector3f.ZERO);
    }
}
