package fr.eloane.gs.game;

import fr.eloane.gs.engine.input.CameraInput;
import fr.eloane.gs.engine.input.InputManager;
import fr.eloane.gs.engine.input.KeyInput;
import fr.eloane.gs.engine.input.controls.ActionListener;
import fr.eloane.gs.engine.input.controls.KeyTrigger;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.Camera;

/**
 * Deplacement du joueur : marche au sol avec collisions contre la grille du niveau et les
 * portes fermees, en glissant le long des murs axe par axe. La souris (camera libre de
 * jME) ne sert plus qu'a tourner la vue. F bascule en vol libre, sans collisions, pour
 * explorer.
 *
 * <p>Touches : ZQSD (AZERTY), WASD (QWERTY), fleches haut / bas pour avancer et reculer,
 * gauche / droite pour tourner ; regard a la souris.
 */
final class PlayerMovement implements ActionListener {

    /**
     * Vitesse de marche en cellules par seconde du corps de depart du niveau 01 (soldat,
     * +0x3A = 14) : etalonnage du moteur. Le jeu lit la vitesse dans la fiche du corps
     * incarne (+0x3A en marchant, +0x3C en courant) puis la lisse par des tables
     * d'acceleration ; ici chaque corps garde le rapport de ses valeurs a celles du soldat.
     */
    static final float WALK_SPEED = 6f;
    static final int REFERENCE_WALK = 14;
    static final float FLY_SPEED = 10f;

    private static final String FORWARD = "Avancer";
    private static final String BACK = "Reculer";
    private static final String LEFT = "Gauche";
    private static final String RIGHT = "Droite";
    private static final String FLY = "VolLibre";
    private static final String RUN = "Courir";

    private final Camera cam;
    private LevelScene scene;
    private boolean forward;
    private boolean back;
    private boolean left;
    private boolean right;
    private boolean flying;
    private boolean running;
    /** Reglage « always run » du menu : courir sans tenir la touche. */
    private boolean alwaysRun;

    void setAlwaysRun(boolean on) {
        alwaysRun = on;
    }
    private float walkSpeed = WALK_SPEED;
    private float runSpeed = WALK_SPEED * 1.5f;

    /** Vitesses du corps incarne : WORD +0x3A (marche) et +0x3C (course) de sa fiche. */
    void setBodySpeeds(int walk, int run) {
        if (walk <= 0) {
            return;
        }
        walkSpeed = speedOf(walk);
        runSpeed = speedOf(Math.max(walk, run));
    }

    /**
     * Vitesse en cases par seconde d'une valeur de fiche : vitesse / 2 unites (64 par case)
     * par tick de 1/50 s, comme les ennemis ; soldat 14 : 5,5 cases/s, course 21 : 8,2.
     */
    static float speedOf(int field) {
        return field / 2f * 50f / 64f;
    }

    PlayerMovement(Camera cam, LevelScene scene) {
        this.cam = cam;
        this.scene = scene;
    }

    /** Changement de niveau. */
    void setScene(LevelScene scene) {
        this.scene = scene;
    }

    /** Remplace les deplacements de la camera libre de jME par les notres. */
    void register(InputManager input) {
        for (String m : new String[]{"FLYCAM_Forward", "FLYCAM_Backward", "FLYCAM_StrafeLeft",
            "FLYCAM_StrafeRight", "FLYCAM_Lower", "FLYCAM_Rise"}) {
            if (input.hasMapping(m)) {
                input.deleteMapping(m);
            }
        }
        // la camera libre lie aussi les fleches a la rotation : fleche haut levait la vue en
        // avancant. Regard haut / bas a la souris seule, fleches gauche / droite pour tourner.
        // (fleches gauche / droite : rotation de la camera libre, gardee)
        unbindKey(input, CameraInput.FLYCAM_UP, KeyInput.KEY_UP);
        unbindKey(input, CameraInput.FLYCAM_DOWN, KeyInput.KEY_DOWN);
        input.addMapping(FORWARD, new KeyTrigger(KeyInput.KEY_Z), new KeyTrigger(KeyInput.KEY_W),
                new KeyTrigger(KeyInput.KEY_UP));
        input.addMapping(BACK, new KeyTrigger(KeyInput.KEY_S), new KeyTrigger(KeyInput.KEY_DOWN));
        input.addMapping(LEFT, new KeyTrigger(KeyInput.KEY_Q), new KeyTrigger(KeyInput.KEY_A));
        input.addMapping(RIGHT, new KeyTrigger(KeyInput.KEY_D));
        // vol libre : seulement pour le debogage (-Dgs.fly=true), la touche F (voisine de D en
        // AZERTY) l'activait par megarde
        if (Boolean.getBoolean("gs.fly")) {
            input.addMapping(FLY, new KeyTrigger(KeyInput.KEY_F));
        }
        // courir : Maj droite, comme le jeu (manuel)
        input.addMapping(RUN, new KeyTrigger(KeyInput.KEY_RSHIFT));
        input.addListener(this, FORWARD, BACK, LEFT, RIGHT, FLY, RUN);
    }

    /** Retire une touche d'une action de la camera libre, sans toucher a ses ecouteurs. */
    private static void unbindKey(InputManager input, String mapping, int key) {
        if (input.hasMapping(mapping)) {
            input.deleteTrigger(mapping, new KeyTrigger(key));
        }
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        switch (name) {
            case FORWARD -> forward = pressed;
            case BACK -> back = pressed;
            case LEFT -> left = pressed;
            case RIGHT -> right = pressed;
            case RUN -> running = pressed;
            case FLY -> {
                if (pressed) {
                    flying = !flying;
                    if (!flying) {
                        land();
                    }
                }
            }
            default -> {
            }
        }
    }

    /** Une touche de deplacement est tenue (le jeu demarre alors le balancement). */
    boolean hasMoveInput() {
        return forward || back || left || right;
    }

    boolean isFlying() {
        return flying;
    }

    /** Pour les essais automatiques : maintient ou relache « avancer ». */
    void holdForward(boolean hold) {
        forward = hold;
    }

    void update(float tpf) {
        if (!flying) {
            // vue toujours horizontale, comme le jeu : la souris ne fait que tourner
            float[] a = cam.getRotation().toAngles(null);
            if (Math.abs(a[0]) > 1e-4f || Math.abs(a[2]) > 1e-4f) {
                cam.setRotation(new fr.eloane.gs.engine.math.Quaternion().fromAngles(0, a[1], 0));
            }
        }
        float f = (forward ? 1 : 0) - (back ? 1 : 0);
        float s = (right ? 1 : 0) - (left ? 1 : 0);
        if (f == 0 && s == 0) {
            return;
        }
        Vector3f dir = cam.getDirection().clone();
        Vector3f side = cam.getLeft().negate();
        if (flying) {
            Vector3f move = dir.mult(f).addLocal(side.mult(s)).normalizeLocal().multLocal(FLY_SPEED * tpf);
            cam.setLocation(cam.getLocation().add(move));
            return;
        }
        dir.y = 0;
        side.y = 0;
        Vector3f move = dir.normalizeLocal().multLocal(f).addLocal(side.normalizeLocal().multLocal(s));
        if (move.lengthSquared() < 1e-6f) {
            return;
        }
        move.normalizeLocal().multLocal((running || alwaysRun ? runSpeed : walkSpeed) * tpf);
        Vector3f p = cam.getLocation().clone();
        // par petits pas (une image longue ne doit pas faire sauter une paroi), un axe apres
        // l'autre : on glisse le long d'un mur au lieu de s'y arreter net
        int steps = Math.max(1, (int) Math.ceil(move.length() / 0.2f));
        float dx = move.x / steps;
        float dz = move.z / steps;
        float stepLen = move.length() / steps;
        for (int i = 0; i < steps; i++) {
            boolean xOk = walkable(p.x + dx, p.z);
            boolean zOk = walkable(p.x, p.z + dz);
            if (xOk && zOk && walkable(p.x + dx, p.z + dz)) {
                p.x += dx;
                p.z += dz;
            } else if (zOk && Math.abs(dz) > 1e-5f) {
                // contre un mur : on glisse le long, a pleine vitesse
                float sz = Math.signum(dz) * stepLen;
                p.z += walkable(p.x, p.z + sz) ? sz : dz;
            } else if (xOk && Math.abs(dx) > 1e-5f) {
                float sx = Math.signum(dx) * stepLen;
                p.x += walkable(p.x + sx, p.z) ? sx : dx;
            }
        }
        cam.setLocation(p);
    }

    /** Fin du vol libre : retour a hauteur des yeux, sur une case franchissable si possible. */
    private void land() {
        Vector3f p = cam.getLocation().clone();
        p.y = LevelScene.EYE_HEIGHT;
        cam.setLocation(p);
    }

    /**
     * Rayon du joueur : le jeu traite le joueur comme un point, tenu loin des murs par les
     * cases de marge (0x0800) ; la ou il n'y en a pas, la camera jME (plan proche a 0,05)
     * finirait par voir au travers d'un mur colle : 0,1 case, le minimum, pour garder la
     * meme liberte de mouvement que le point du jeu.
     */
    static final float RADIUS = 0.1f;

    private boolean walkable(float x, float z) {
        return cellOk(x, z) && cellOk(x + RADIUS, z) && cellOk(x - RADIUS, z)
                && cellOk(x, z + RADIUS) && cellOk(x, z - RADIUS) && !scene.enemyAt(x, z);
    }

    private boolean cellOk(float x, float z) {
        return scene.isWalkable((int) Math.floor(x), (int) Math.floor(z));
    }
}
