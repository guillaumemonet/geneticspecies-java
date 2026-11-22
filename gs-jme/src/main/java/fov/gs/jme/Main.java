package fov.gs.jme;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import com.jme3.util.BufferUtils;
import fov.gs.data.GsFile;
import fov.gs.data.Level;
import fov.gs.data.LevelMap;
import fov.gs.data.StageFile;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL11;

/**
 * Visite d'un niveau Genetic Species, decode a la volee depuis les fichiers d'origine du
 * joueur. Aucune donnee du jeu n'est embarquee.
 *
 * <pre>
 * arguments : [niveau, ex. 01] [dossier GeneticSpecies]
 * Page suivante / precedente : niveau suivant / precedent
 * -Dgs.shot=fichier.png : capture d'ecran apres quelques images, puis sortie
 * -Dgs.cam=x,y,z        : position de la camera (x = colonne, z = rangee, y = hauteur)
 * -Dgs.yaw=degres       : cap ; 0 = vers +Z (rangees croissantes), 90 = vers +X,
 *                         -90 = vers -X, 180 = vers -Z (camera jME sans rotation : +Z)
 * </pre>
 *
 * Les ascenseurs menent d'un niveau a l'autre (fichiers StageNN.langue, un par dizaine de
 * niveaux) ; la destination 0xFE termine la partie par la sequence de fin (LevelFE.Objects).
 * -Dgs.outro=secondes : jouer la sequence de fin des le depart, avancee de ce temps.
 */
public final class Main extends SimpleApplication {

    private static final Path DEFAULT_DATA = Path.of("..", "sources", "Genetics", "GeneticSpecies");
    private static final Pattern LEVEL_MAP = Pattern.compile("Level(\\d\\d)\\.Map");

    /** Rendus qui trahissent la puce integree d'un portable a double carte. */
    private static final Pattern INTEGRATED = Pattern.compile(
            "Intel.*(HD|UHD|Iris)|AMD Radeon\\(TM\\) Graphics|Microsoft Basic Render", Pattern.CASE_INSENSITIVE);

    /** Distance a laquelle Espace ou E ouvre une porte (centre de la porte, en cellules). */
    private static final float DOOR_REACH = 3.5f;
    /** Distance a laquelle on actionne un interrupteur (une de ses cellules). */
    private static final float SWITCH_REACH = 2.5f;

    private final Path data;
    private final List<String> levels;
    private final Path shot;
    private final int shotFrame = Integer.getInteger("gs.frames", 30);
    private Level level;
    private LevelScene scene;
    private Node sceneRoot;
    private FilterPostProcessor fpp;
    private PlayerMovement movement;
    private BitmapText hud;
    private BitmapText liftText;
    private BitmapText healthText;
    /** Sante du joueur (provisoire : la fiche du corps controle n'est pas lue). */
    private static final int PLAYER_HEALTH = 100;
    private int health = PLAYER_HEALTH;
    private int energy;
    private static final int INVENTORY_SLOTS = 3;
    private final List<Integer> inventory = new ArrayList<>();
    /** Essais : -Dgs.alert=true alerte tous les ennemis et suit le plus proche. */
    private static final boolean ALERT_TEST = Boolean.getBoolean("gs.alert");
    private boolean alertDone;
    private float alertClock;
    private float respawnT = -1;
    private StageFile stage;
    private List<StageFile.Destination> liftMenu;
    private int liftMenuLift = -1;
    private int liftChoice;
    /** Rayon (en cases) autour d'un point d'arrivee dans lequel on est « dans la cabine ». */
    private static final float LIFT_RADIUS = 2.5f;
    private OutroPlayer outro;
    private HandWeaponView weaponView;
    /** Arme du corps incarne (objet d'inventaire 0-31), -1 = a lire dans le niveau. */
    private int bodyWeapon = -1;
    /** Emplacement choisi : 0 = arme du corps, 1 a 3 = inventaire (touches 1 a 4). */
    private int selected;
    private String gpu = "";
    private float walkSeconds = Float.parseFloat(System.getProperty("gs.walk", "0"));
    private int frames;

    private Main(Path data, List<String> levels, Level level, Path shot) {
        this.data = data;
        this.levels = levels;
        this.level = level;
        this.shot = shot;
    }

    public static void main(String[] args) throws IOException {
        String number = args.length > 0 ? String.format(Locale.ROOT, "%02d", Integer.parseInt(args[0])) : "01";
        Path data = args.length > 1 ? Path.of(args[1]) : DEFAULT_DATA;
        Level level = Level.load(data, number);
        String shotProp = System.getProperty("gs.shot");

        Main app = new Main(data, availableLevels(data), level, shotProp == null ? null : Path.of(shotProp));
        AppSettings s = new AppSettings(true);
        s.setTitle("Genetic Species");
        s.setResolution(1280, 720);
        s.setVSync(true);
        s.setGammaCorrection(false);
        app.setSettings(s);
        app.setShowSettings(false);
        app.setDisplayStatView(false);
        app.start();
    }

    /** Numeros des niveaux jouables du dossier (fichier Map avec l'en-tete Genetic_Species). */
    static List<String> availableLevels(Path data) throws IOException {
        List<String> out = new ArrayList<>();
        try (Stream<Path> s = Files.list(data)) {
            for (Path p : s.sorted().toList()) {
                Matcher m = LEVEL_MAP.matcher(p.getFileName().toString());
                if (m.matches() && GsFile.isGsFile(Files.readAllBytes(p))) {
                    out.add(m.group(1));
                }
            }
        }
        return out;
    }

    @Override
    public void simpleInitApp() {
        gpu = checkGpu();
        viewPort.setBackgroundColor(ColorRGBA.Black);
        cam.setFrustumPerspective(70f, (float) cam.getWidth() / cam.getHeight(), 0.05f, 400f);
        flyCam.setDragToRotate(false);

        hud = new BitmapText(guiFont);
        hud.setLocalTranslation(8, cam.getHeight() - 8, 0);
        guiNode.attachChild(hud);
        liftText = new BitmapText(guiFont);
        liftText.setColor(ColorRGBA.Yellow);
        liftText.setLocalTranslation(8, 60, 0);
        guiNode.attachChild(liftText);
        healthText = new BitmapText(guiFont);
        healthText.setColor(ColorRGBA.Green);
        healthText.setLocalTranslation(8, 30, 0);
        guiNode.attachChild(healthText);
        try {
            fov.gs.data.HandWeapons hands = fov.gs.data.HandWeapons.read(data);
            if (hands != null) {
                weaponView = new HandWeaponView(hands, assetManager, cam.getWidth(), cam.getHeight());
                guiNode.attachChild(weaponView.node());
            } else {
                System.err.println("Fichiers Winsiz absents : pas d'arme en main");
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Armes en main illisibles : " + e.getMessage());
        }

        showLevel(level);
        String camProp = System.getProperty("gs.cam");
        if (camProp != null) {
            cam.setLocation(parseVec(camProp));
        }
        String yawProp = System.getProperty("gs.yaw");
        if (yawProp != null) {
            cam.setRotation(new Quaternion().fromAngles(0, Float.parseFloat(yawProp) * FastMath.DEG_TO_RAD, 0));
        }

        movement = new PlayerMovement(cam, scene);
        movement.register(inputManager);
        inputManager.addMapping("Ouvrir", new KeyTrigger(KeyInput.KEY_SPACE), new KeyTrigger(KeyInput.KEY_E));
        inputManager.addMapping("NiveauSuivant", new KeyTrigger(KeyInput.KEY_PGDN));
        inputManager.addMapping("NiveauPrecedent", new KeyTrigger(KeyInput.KEY_PGUP));
        inputManager.addMapping("Partir", new KeyTrigger(KeyInput.KEY_RETURN));
        int[] slotKeys = {KeyInput.KEY_1, KeyInput.KEY_2, KeyInput.KEY_3, KeyInput.KEY_4};
        for (int i = 0; i < slotKeys.length; i++) {
            final int slot = i;
            inputManager.addMapping("Emplacement" + i, new KeyTrigger(slotKeys[i]));
            inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
                if (pressed && outro == null) {
                    select(slot);
                }
            }, "Emplacement" + i);
        }
        inputManager.addMapping("Tirer", new com.jme3.input.controls.MouseButtonTrigger(
                com.jme3.input.MouseInput.BUTTON_LEFT), new KeyTrigger(KeyInput.KEY_LCONTROL));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (pressed) {
                fire();
            }
        }, "Tirer");
        BitmapText cross = new BitmapText(guiFont);
        cross.setText("+");
        cross.setLocalTranslation(cam.getWidth() / 2f - cross.getLineWidth() / 2, cam.getHeight() / 2f
                + cross.getLineHeight() / 2, 0);
        guiNode.attachChild(cross);
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (!pressed) {
                return;
            }
            if (outro != null) {
                if (!name.startsWith("Niveau")) {
                    outro.skip();
                }
                return;
            }
            switch (name) {
                case "Ouvrir" -> use();
                case "Partir" -> takeLift();
                case "NiveauSuivant" -> changeLevel(+1);
                case "NiveauPrecedent" -> changeLevel(-1);
                default -> {
                }
            }
        }, "Ouvrir", "Partir", "NiveauSuivant", "NiveauPrecedent");
        // essai : tirer N fois droit devant
        for (int i = 0; i < Integer.getInteger("gs.fire", 0); i++) {
            fire();
        }
        // essai : prendre la k-ieme destination de l'ascenseur ou l'on se trouve
        String liftProp = System.getProperty("gs.lift");
        if (liftProp != null) {
            // Espace ouvre d'abord la porte de la cabine si elle est fermee, puis le menu
            for (int tries = 0; tries < 4 && liftMenu == null; tries++) {
                use();
                scene.update(cam.getLocation(), 0f);
            }
            for (int i = 0; i < Integer.parseInt(liftProp); i++) {
                use();
            }
            takeLift();
        }

        String outroProp = System.getProperty("gs.outro");
        if (outroProp != null) {
            startOutro();
            for (float left = Float.parseFloat(outroProp); left > 0 && outro != null; left -= 0.05f) {
                outro.update(Math.min(0.05f, left));
            }
        }

        // essai : enchainer N changements de niveau dans la meme fenetre
        for (int i = 0; i < Integer.getInteger("gs.cycle", 0); i++) {
            changeLevel(+1);
        }
        if (Boolean.getBoolean("gs.open")) {
            System.out.println("Portes ouvertes au depart : " + scene.openDoorsNear(cam.getLocation(), DOOR_REACH));
        }
        if (Boolean.getBoolean("gs.use")) {
            System.out.println("Interrupteur actionne au depart : " + scene.useSwitchNear(cam.getLocation(), SWITCH_REACH));
        }
        if (shot != null && outro == null) {
            hideTextForShot();
        }
    }

    /** Construit la scene du niveau et place le joueur a son depart. */
    private void showLevel(Level lvl) {
        showLevel(lvl, 0);
    }

    /** Construit la scene du niveau et place le joueur au point d'arrivee {@code arrival}. */
    private void showLevel(Level lvl, int arrival) {
        if (sceneRoot != null) {
            rootNode.detachChild(sceneRoot);
        }
        if (fpp != null) {
            viewPort.removeProcessor(fpp);
            fpp = null;
        }
        level = lvl;
        scene = new LevelScene(lvl, assetManager);
        long t0 = System.nanoTime();
        sceneRoot = scene.build();
        rootNode.attachChild(sceneRoot);
        scene.setSounds(new Sounds(lvl.samples(), sceneRoot));
        System.out.printf(Locale.ROOT, "Niveau %s construit en %d ms : %s%n", lvl.number(),
                (System.nanoTime() - t0) / 1_000_000, scene.stats());

        if (!"off".equals(System.getProperty("gs.shade"))) {
            // assombrissement a la distance calcule comme le jeu (en-tete du niveau, $5E626)
            fpp = new FilterPostProcessor(assetManager);
            fpp.addFilter(new ShadeFilter(lvl.map()));
            viewPort.addProcessor(fpp);
        }
        List<LevelMap.Start> arrivals = lvl.map().arrivals();
        LevelMap.Start at = arrivals.get(Math.min(arrival, arrivals.size() - 1));
        cam.setLocation(new Vector3f(at.x() / (float) LevelMap.CELL_UNITS, LevelScene.EYE_HEIGHT,
                at.z() / (float) LevelMap.CELL_UNITS));
        cam.setRotation(new Quaternion().fromAngles(0,
                LevelScene.yawDegrees(at.angle()) * FastMath.DEG_TO_RAD, 0));
        if (movement != null) {
            movement.setScene(scene);
        }
        health = PLAYER_HEALTH;
        respawnT = -1;
        scene.setPlayerHit(this::playerHit);
        scene.setPickupHandler(this::take);
        if (bodyWeapon < 0) {
            bodyWeapon = startWeapon(lvl);
        }
        equip();
        updateHealth();
        try {
            stage = StageFile.forLevel(data, lvl.number());
        } catch (IOException | RuntimeException e) {
            stage = null;
            System.err.println("Fichier d'etape illisible : " + e.getMessage());
        }
        closeLiftMenu();
        hud.setText("Genetic Species - niveau " + lvl.number() + "   |   ZQSD/WASD, souris, Espace ou E : ouvrir / "
                + "actionner, F : vol libre, Page suiv./prec. : niveau, Echap : quitter\n" + gpu);
    }

    private void changeLevel(int step) {
        bodyWeapon = -1;
        int i = levels.indexOf(level.number());
        String next = levels.get(Math.floorMod(i + step, levels.size()));
        try {
            showLevel(Level.load(data, next));
        } catch (IOException | RuntimeException e) {
            System.err.println("Niveau " + next + " illisible : " + e.getMessage());
        }
    }

    /**
     * Action : ouvrir une porte proche, sinon actionner l'interrupteur le plus proche,
     * sinon, dans une cabine d'ascenseur, ouvrir ou faire defiler le menu des destinations.
     */
    private void use() {
        if (scene.openDoorsNear(cam.getLocation(), DOOR_REACH) > 0
                || scene.useSwitchNear(cam.getLocation(), SWITCH_REACH)) {
            return;
        }
        int lift = liftHere();
        if (lift < 0 || stage == null) {
            return;
        }
        if (liftMenu == null || liftMenuLift != lift) {
            List<StageFile.Destination> all = stage.destinations(Integer.parseInt(level.number(), 16), lift);
            List<StageFile.Destination> others = new ArrayList<>();
            for (StageFile.Destination d : all) {
                if (!(d.levelName().equals(level.number()) && d.arrival() == lift)) {
                    others.add(d);
                }
            }
            if (others.isEmpty()) {
                return;
            }
            liftMenu = others;
            liftMenuLift = lift;
            liftChoice = 0;
        } else {
            liftChoice = (liftChoice + 1) % liftMenu.size();
        }
        StageFile.Destination d = liftMenu.get(liftChoice);
        liftText.setText("Ascenseur " + lift + " -> " + (d.isEnd() ? "fin de la partie"
                : "niveau " + d.levelName() + ", ascenseur " + d.arrival())
                + "   [Espace : destination suivante, Entree : partir]");
    }

    private void playerHit(int damage, String by) {
        if (respawnT >= 0) {
            return;
        }
        health = Math.max(0, health - damage);
        System.out.printf(Locale.ROOT, "Touche par %s : -%d, sante %d%n", by, damage, health);
        updateHealth();
        if (health == 0) {
            respawnT = 2f;
            healthText.setText("Vous etes mort - le niveau va redemarrer");
            healthText.setColor(ColorRGBA.Red);
        }
    }

    private void updateHealth() {
        StringBuilder inv = new StringBuilder();
        for (int t : inventory) {
            inv.append(inv.isEmpty() ? "" : ", ").append(String.format(Locale.ROOT, "objet %02X", t));
        }
        String hand = selected == 0 ? "arme du corps (objet " + bodyWeapon + ")"
                : selected <= inventory.size() ? String.format(Locale.ROOT, "objet %02X", inventory.get(selected - 1))
                : "rien";
        healthText.setText("Sante : " + health + "   Energie : " + energy + "   En main [" + (selected + 1) + "] : "
                + hand + "   Inventaire (" + inventory.size() + "/" + INVENTORY_SLOTS + ") : "
                + (inv.isEmpty() ? "vide" : inv) + "   [1-4 : choisir]");
        healthText.setColor(health > 30 ? ColorRGBA.Green : ColorRGBA.Orange);
    }

    /**
     * Ramassage : soin (classe 08) et energie (04) s'appliquent tout de suite, avec la
     * quantite de la fiche (provisoire : son echelle n'est pas confirmee) ; un objet
     * d'inventaire (02) prend une des 3 places (manuel : touches F1 a F3).
     */
    private boolean take(fov.gs.data.ObjectFrames.ObjectType t) {
        switch (t.itemClass()) {
            case fov.gs.data.ObjectFrames.ObjectType.HEALTH -> {
                if (health >= PLAYER_HEALTH) {
                    return false;
                }
                health = Math.min(PLAYER_HEALTH, health + t.strength());
            }
            case fov.gs.data.ObjectFrames.ObjectType.ENERGY -> energy += t.strength();
            default -> {
                if (inventory.size() >= INVENTORY_SLOTS) {
                    return false;
                }
                inventory.add(t.number());
            }
        }
        System.out.printf(Locale.ROOT, "Ramasse : objet %02X (classe %02X, quantite %d)%n", t.number(),
                t.itemClass(), t.strength());
        updateHealth();
        return true;
    }

    /** Tir droit devant (les degats et le son de l'arme du joueur restent a decoder). */
    private void fire() {
        if (respawnT >= 0 || outro != null || weaponView != null && !weaponView.armed()) {
            return;
        }
        if (weaponView != null) {
            weaponView.fire();
        }
        LevelScene.Shot s = scene.shoot(cam.getLocation(), cam.getDirection());
        System.out.printf(Locale.ROOT, "Tir : %s a %.1f cases%s%n", s.what(), s.distance(),
                s.killed() ? ", detruit" : "");
    }

    /** Index de l'ascenseur dont la cabine contient le joueur, -1 sinon. */
    private int liftHere() {
        List<LevelMap.Start> arrivals = level.map().arrivals();
        for (int i = 0; i < arrivals.size(); i++) {
            float dx = arrivals.get(i).x() / (float) LevelMap.CELL_UNITS - cam.getLocation().x;
            float dz = arrivals.get(i).z() / (float) LevelMap.CELL_UNITS - cam.getLocation().z;
            if (dx * dx + dz * dz <= LIFT_RADIUS * LIFT_RADIUS) {
                return i;
            }
        }
        return -1;
    }

    /** Part vers la destination choisie dans le menu de l'ascenseur. */
    private void takeLift() {
        if (liftMenu == null) {
            return;
        }
        StageFile.Destination d = liftMenu.get(liftChoice);
        if (d.isEnd()) {
            startOutro();
            return;
        }
        try {
            System.out.println("Ascenseur : niveau " + d.levelName() + ", arrivee " + d.arrival());
            showLevel(Level.load(data, d.levelName()), d.arrival());
        } catch (IOException | RuntimeException e) {
            System.err.println("Niveau " + d.levelName() + " illisible : " + e.getMessage());
        }
    }

    /**
     * Fin de la partie : le jeu d'origine quitte et lance LevelFE.Map, qui joue
     * LevelFE.Objects ; ici la sequence passe en plein ecran, puis une nouvelle partie
     * reprend au premier niveau.
     */
    private void startOutro() {
        java.nio.file.Path file = fov.gs.data.Outro.locate(data);
        if (file == null) {
            System.err.println("Sequence de fin absente (LevelFE.Objects)");
            return;
        }
        fov.gs.data.Outro o;
        try {
            o = fov.gs.data.Outro.read(file);
        } catch (IOException | RuntimeException e) {
            System.err.println("Sequence de fin illisible : " + e.getMessage());
            return;
        }
        closeLiftMenu();
        rootNode.detachChild(sceneRoot);
        if (fpp != null) {
            viewPort.removeProcessor(fpp);
            fpp = null;
        }
        // l'interface du niveau se cache ; la sequence s'affiche seule dans le noeud 2D
        for (com.jme3.scene.Spatial child : guiNode.getChildren()) {
            child.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
        }
        setDisplayFps(false);
        outro = new OutroPlayer(o, assetManager, cam.getWidth(), cam.getHeight(), this::endOutro);
        guiNode.attachChild(outro.node());
        System.out.println("Sequence de fin : " + o.pages().size() + " pages et le generique");
    }

    private void endOutro() {
        if (outro == null) {
            return;
        }
        guiNode.detachChild(outro.node());
        setDisplayFps(shot == null);
        outro = null;
        for (com.jme3.scene.Spatial child : guiNode.getChildren()) {
            child.setCullHint(com.jme3.scene.Spatial.CullHint.Inherit);
        }
        if (shot != null) {
            hideTextForShot();
        }
        inventory.clear();
        energy = 0;
        bodyWeapon = -1;
        selected = 0;
        try {
            showLevel(Level.load(data, levels.get(0)));
        } catch (IOException | RuntimeException e) {
            System.err.println("Nouvelle partie impossible : " + e.getMessage());
        }
    }

    /** Arme du corps de depart du niveau (fiche de l'ennemi incarne, WORD +0x4E). */
    private static int startWeapon(Level lvl) {
        try {
            return lvl.objects().enemyType(lvl.map().playerBody()).word(0x4E);
        } catch (RuntimeException e) {
            System.err.println("Corps du joueur illisible : " + e.getMessage());
            return -1;
        }
    }

    /** Choisit l'emplacement : 0 = arme du corps, 1 a 3 = objets ramasses. */
    private void select(int slot) {
        if (slot > inventory.size()) {
            return;
        }
        selected = slot;
        equip();
        updateHealth();
    }

    /** Met en main l'objet de l'emplacement choisi (objet 0xE0 + n -> arme n). */
    private void equip() {
        if (weaponView == null) {
            return;
        }
        int item = -1;
        if (selected == 0) {
            item = bodyWeapon;
        } else if (selected <= inventory.size()) {
            item = inventory.get(selected - 1) - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT;
        }
        weaponView.show(item, level.palette());
    }

    /** Captures de documentation : textes caches, arme visible. */
    private void hideTextForShot() {
        setDisplayFps(false);
        for (com.jme3.scene.Spatial child : guiNode.getChildren()) {
            if (weaponView == null || child != weaponView.node()) {
                child.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
            }
        }
    }

    private void closeLiftMenu() {
        liftMenu = null;
        liftMenuLift = -1;
        if (liftText != null) {
            liftText.setText("");
        }
    }

    /**
     * Affiche la carte graphique utilisee et previent franchement si c'est la puce
     * integree : sous Windows, java.exe ne peut pas choisir sa carte lui-meme.
     */
    private String checkGpu() {
        String renderer = GL11.glGetString(GL11.GL_RENDERER);
        String vendor = GL11.glGetString(GL11.GL_VENDOR);
        System.out.println("Carte graphique : " + renderer + " (" + vendor + ")");
        if (renderer != null && INTEGRATED.matcher(renderer).find()) {
            String warn = """
                    ATTENTION : le rendu tourne sur la carte graphique INTEGREE (%s).
                    Les performances seront mauvaises et toute mesure faite ainsi est fausse.
                    Correctif : Parametres Windows > Systeme > Affichage > Graphiques,
                    ajouter java.exe et javaw.exe, et choisir "Hautes performances".""".formatted(renderer);
            System.err.println(warn);
            BitmapText t = new BitmapText(guiFont);
            t.setColor(ColorRGBA.Red);
            t.setText(warn);
            t.setLocalTranslation(8, cam.getHeight() / 2f, 0);
            guiNode.attachChild(t);
            return "Carte graphique : " + renderer + "  (INTEGREE !)";
        }
        return "Carte graphique : " + renderer;
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (outro != null) {
            outro.update(tpf);
            countShot();
            return;
        }
        if (walkSeconds > 0) {
            // essai automatique : avancer pendant gs.walk secondes (pas de temps borne pour
            // ne pas sauter une case au premier tour, gonfle par le chargement)
            movement.holdForward(true);
            tpf = Math.min(tpf, 1f / 30f);
            walkSeconds -= tpf;
            if (walkSeconds <= 0) {
                movement.holdForward(false);
                System.out.printf(Locale.ROOT, "Position apres la marche : x=%.2f z=%.2f%n",
                        cam.getLocation().x, cam.getLocation().z);
            }
        }
        if (respawnT >= 0) {
            respawnT -= tpf;
            if (respawnT < 0) {
                try {
                    showLevel(Level.load(data, level.number()));
                } catch (IOException e) {
                    System.err.println("Redemarrage impossible : " + e.getMessage());
                }
            }
            return;
        }
        movement.update(tpf);
        scene.update(cam.getLocation(), tpf);
        if (weaponView != null) {
            weaponView.update(tpf);
        }
        if (ALERT_TEST) {
            if (!alertDone) {
                scene.alertAll();
                alertDone = true;
            }
            alertClock += tpf;
            if (alertClock >= 1f) {
                alertClock = 0;
                System.out.println("Plus proche : " + scene.nearestEnemy());
            }
        }
        countShot();
    }

    /** Capture puis sortie apres gs.frames images quand gs.shot est donne. */
    private void countShot() {
        if (shot == null) {
            return;
        }
        frames++;
        if (frames == shotFrame) {
            saveScreenshot();
            stop();
        }
    }

    private void saveScreenshot() {
        int w = cam.getWidth();
        int h = cam.getHeight();
        ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
        renderer.readFrameBuffer(null, buf);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                img.setRGB(x, y, (buf.get(i) & 0xFF) << 16 | (buf.get(i + 1) & 0xFF) << 8 | (buf.get(i + 2) & 0xFF));
            }
        }
        try {
            if (shot.getParent() != null) {
                Files.createDirectories(shot.getParent());
            }
            ImageIO.write(img, "png", shot.toFile());
            System.out.println("Capture : " + shot.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("Capture impossible : " + e.getMessage());
        }
    }

    /** Pour placer la camera ailleurs qu'au depart (captures de verification). */
    static Vector3f parseVec(String s) {
        String[] p = s.split(",");
        return new Vector3f(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]));
    }
}
