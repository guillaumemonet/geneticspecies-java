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
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.system.AppSettings;
import com.jme3.util.BufferUtils;
import fov.gs.data.GsFile;
import fr.eloane.kit.data.DataDirs;
import fr.eloane.kit.data.DiskSet;
import fr.eloane.kit.data.PortConfig;
import fr.eloane.kit.launcher.PortLauncher;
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

    /** Fichiers du jeu a cote du depot, pendant le developpement. */
    private static final Path DEV_DATA = Path.of("..", "sources", "Genetics");
    private static final Pattern LEVEL_MAP = Pattern.compile("Level(\\d\\d)\\.Map");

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
    /** Resistance du joueur : force du corps incarne x multiplicateur du niveau (+0x40). */
    private int maxHealth = 100;
    /** Vrai au debut d'une partie ou apres la mort : sante pleine au prochain niveau. */
    private boolean fullHealth = true;
    private int health = 100;
    private fov.gs.data.HandWeapons hands;
    /** Munitions de chaque arme (le jeu les tient dans ses fiches d'armes, +0x04). */
    private final java.util.Map<Integer, Integer> ammo = new java.util.HashMap<>();
    private float nextFireT;
    /** Coups tires dans le chargeur de chaque arme (+0x24 de la fiche en jeu). */
    private final java.util.Map<Integer, Integer> magazineShots = new java.util.HashMap<>();
    private float clock;
    private int energy;
    /**
     * Places d'objets : trois emplacements F1 a F3 ($568A2-$568A6), F1 etant l'arme du corps
     * (manuel : « hold up to 3 items », « default weapon always resides in the F1 position »).
     */
    private static final int INVENTORY_SLOTS = 2;
    /** Modes de debogage (pas dans le jeu) : aucun degat ; tout l'inventaire du niveau. */
    private boolean godMode = Boolean.getBoolean("gs.god");
    private boolean giveAllMode;

    /** Places d'objets : deux comme le jeu, sans limite apres « give all ». */
    private int slotLimit() {
        return giveAllMode ? 64 : INVENTORY_SLOTS;
    }

    private void toggleGod() {
        godMode = !godMode;
        showMessage(godMode ? "god mode on" : "god mode off");
        System.out.println("Mode dieu : " + (godMode ? "actif" : "coupe"));
    }

    /**
     * « give all » : sante pleine, tous les objets d'inventaire du niveau (armes et cartes,
     * objets 0xE0 + n presents dans LevelNN.Objects, sauf la capsule bioshifter), munitions
     * au maximum, tous les objets permis au corps, inventaire sans limite (molette : choisir).
     */
    private void giveAll() {
        giveAllMode = true;
        health = maxHealth;
        bodyItems = 0xFFFFFFFFL;
        for (int n = 0; n < 32; n++) {
            int type = fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT + n;
            if (n == BIOSHIFTER_POD || n == bodyWeapon || inventory.contains(type)
                    || !level.objects().exists(type) || !level.objects().visible(type)) {
                continue;
            }
            inventory.add(type);
        }
        for (int n = 0; n < 32; n++) {
            ammo.put(n, 0x7CFF);
        }
        cheatAmmo = true;
        updateHealth();
        showMessage("give all");
        System.out.println("Give all : " + inventory.size() + " objets");
    }

    /** Molette : emplacement suivant ou precedent (utile apres « give all »). */
    private void cycleSlot(int step) {
        int n = inventory.size() + 1;
        select(Math.floorMod(selected + step, n));
    }

    /** Une partie a ete enregistree par un point de controle ou une capsule : la mort y ramene. */
    private boolean checkpointSaved;
    private final List<Integer> inventory = new ArrayList<>();
    /** Carte trouvee dans l'inventaire par la derniere condition « objet en main » d'un script. */
    private int carriedKey = -1;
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
    private static final float LIFT_RADIUS = 4.5f;
    private OutroPlayer outro;
    /** Essais : -Dgs.fps=true affiche les images par seconde. */
    private static final boolean FPS_LOG = Boolean.getBoolean("gs.fps");
    private int fpsFrames;
    private float fpsT;
    private float fpsWorst;
    private BriefingPlayer briefing;
    private ShadeFilter shadeFilter;
    /** Premier parametre de la courbe d'assombrissement, que les scripts font varier. */
    private int shadeStart;
    private LiftScreen liftScreen;
    private CdxlPlayer anim;
    /** Ouverture du jeu, comme le script « Genetics » : prologue, animation, titre (0 = finie). */
    private int introStep;
    /** Langue des messages et des briefings (suffixe des fichiers StageNN : French, German...). */
    /** Langue des messages et briefings : -Dgs.langue, sinon reglage du menu, sinon anglais. */
    private String language = System.getProperty("gs.langue", "English");
    /** Etape (chiffre des dizaines) du niveau precedent : un changement montre le briefing. */
    private char lastStage;
    // sonde de transfert (« bioshifter ») : vol pilote, puis prise du corps d'une creature etourdie
    private boolean probing;
    private float probeT;
    private float probeRecharge;
    private final Vector3f bodyPos = new Vector3f();
    private final Quaternion bodyRot = new Quaternion();
    /**
     * Vitesse de la sonde en cases par seconde : le jeu avance chaque tick du vecteur de cap
     * decale de 10 bits ($50EF6-$50F06) ; la table de sinus ($144F8, pointeur $5400C)
     * a une amplitude de 0x7FFF, soit 31 unites par tick (24,2 cases/s) ; duree maximale
     * 150 ticks ($50C3E).
     */
    private static final float PROBE_SPEED = (0x7FFF >> 10) * 50f / 64f;
    private static final float PROBE_SECONDS = 3f;
    /** Essais : -Dgs.probe=N lance N sondes de suite. */
    private int probesLeft = Integer.getInteger("gs.probe", 0);
    private int firesLeft;
    /** Etats des niveaux quittes, et des scripts d'etape (communs aux niveaux d'une dizaine). */
    private final java.util.Map<String, GameSave.LevelMemory> memory = new java.util.HashMap<>();
    private final java.util.Map<String, byte[]> stageMemory = new java.util.HashMap<>();
    /** Essais : -Dgs.report=secondes affiche les deplacements des ennemis apres ce temps. */
    private float reportT = Float.parseFloat(System.getProperty("gs.report", "0"));
    // scripts des niveaux (fichiers StageNN) : variables globales du jeu, gardees d'un niveau a l'autre
    private final int[] scriptVars = new int[fov.gs.data.LevelScript.VARIABLES];
    private final long[] scriptLong = new long[1];
    private fov.gs.data.LevelScript levelScript;
    private fov.gs.data.LevelScript stageScript;
    private boolean levelEntered;
    /** Entree tenue : « continuer » des messages des scripts. */
    private boolean enterHeld;
    private int itemEvent;
    private float scriptTicks;
    private java.util.Set<Integer> touchedLocked = java.util.Set.of();
    private java.util.Set<Integer> openedDoors = java.util.Set.of();
    /** Objet en main change depuis la derniere image ($56890). */
    private boolean itemSwitched;
    private boolean switchUsed;
    private BitmapText messageText;
    /** Messages a la police et aux couleurs du jeu ; messageText ne sert qu'a defaut. */
    private MessageView messageView;
    /** Fond des ecrans de menu (ascenseur, pause). */
    private Backdrop backdrop;
    private fov.gs.data.GameMenus gameMenus;
    private GlyphPainter glyphs;
    private MenuScreen menu;
    private final Preferences prefs = new Preferences(Preferences.defaultFile());
    private PhysicsLevel physics;
    /** Plan portable (Verr. Maj) et cases connues de chaque niveau visite. */
    private MapOverlay mapOverlay;
    private final java.util.Map<String, byte[]> knownCells = new java.util.HashMap<>();
    private boolean ctrlHeld;
    /** « disconnect » : l'ecran « transmission terminated » reste un instant puis se ferme. */
    private float menuCloseT = -1;

    /** Pave du curseur des menus : ligne 0x50 de la table +0x34 ($5AB26), premultiplie. */
    private static ColorRGBA menuCursor(Level lv) {
        if (lv.alpha().hasTrueColor()) {
            // mode 24 bits ($5AB8C) : chaque octet de l'ecran + $56948 (= $50), sature a $FF
            float k = 0x50 / 255f;
            return new ColorRGBA(k, k, k, MenuScreen.ADDITIVE);
        }
        int t = lv.map().liftScreenTable();
        if (!lv.alpha().exists(t)) {
            return new ColorRGBA(0.3f, 0.3f, 0.3f, 0.3f);
        }
        fov.gs.data.AlphaTables.Blend b = lv.alpha().fit(t, 0x50, lv.palette());
        if (b.alpha() < 128) {
            // la ligne 0x50 ramene les couleurs vers des gris moyens (0 -> 3B3B3B, 128 -> 464646) :
            // effet non lineaire que l'equivalent alpha efface presque ; gris a moitie opaque
            return new ColorRGBA(0.2f, 0.2f, 0.2f, 0.55f);
        }
        int p = b.premultiplied();
        return new ColorRGBA((p >> 16 & 255) / 255f, (p >> 8 & 255) / 255f, (p & 255) / 255f, b.alpha() / 255f);
    }

    /** Ouvre un ecran du jeu sur le fond des menus ; le jeu s'arrete pendant ce temps. */
    private void openMenu(int index) {
        if (menu == null || outro != null || briefing != null || anim != null) {
            return;
        }
        playCommon(LevelMap.CommonSound.MENU_OPEN);
        menu.open(index);
        if (backdrop != null) {
            backdrop.show(true);
        }
        flyCam.setEnabled(false);
    }

    /** Consequences des choix des menus du jeu. */
    private final class MenuActions implements MenuScreen.Actions {

        @Override
        public int item(fov.gs.data.GameMenus.Page page, String item) {
            switch (item) {
                case "exit to os":
                    stop();
                    return -1;
                case "information":
                    return fov.gs.data.GameMenus.INFORMATION;
                case "level code":
                    return fov.gs.data.GameMenus.LEVEL_CODE;
                case "load saved game":
                    if (!Files.exists(GameSave.defaultFile())) {
                        return 19;                                       // « the saved game was not found »
                    }
                    menu.close();
                    loadGame();
                    return -1;
                case "config settings":
                    return fov.gs.data.GameMenus.CONFIG_SETTINGS;
                case "engine settings":
                    return fov.gs.data.GameMenus.ENGINE_SETTINGS;
                case "game settings":
                    return 10;
                case "audio settings":
                    return 11;
                case "player control":
                    return 59;
                case "control setup":
                    return 48;
                case "advanced settings":
                    return 17;
                case "language options":
                    return 24;
                case "misc settings":
                    return 6;
                case "display settings":
                    return 16;
                case "area blueprint":
                    return fov.gs.data.GameMenus.BLUEPRINT;
                case "marble eyes":
                    return 14;
                case "disconnect":
                    menuCloseT = 1f;
                    return fov.gs.data.GameMenus.TRANSMISSION_END;
                case "return to game":
                    menu.close();
                    return -1;
                case "quit game":
                    menu.close();
                    newGame();
                    return -1;
                case "save settings":
                    prefs.save();
                    return -2;
                case "use settings":
                case "exit":
                case "okay!":
                case "i will!":
                    return -2;
                case "more":
                    return page.index() == 24 || page.index() == 25 || page.index() >= 59 && page.index() < 63
                            ? page.index() + 1 : -2;
                default:
                    break;
            }
            String lang = languageFile(item);
            if (lang != null) {
                setLanguage(lang);
                return -2;
            }
            // sous-ecrans des credits, trouves par leur titre
            for (String t : new String[]{item, item + " fx", item.replace("  ", " & ")}) {
                fov.gs.data.GameMenus.Page p = gameMenus.pageTitled(t);
                if (p != null && p != page) {
                    return p.index();
                }
            }
            return -1;
        }

        @Override
        public void option(String label, int choice, String value) {
            prefs.set(label, value);
            applySetting(label, value);
        }

        @Override
        public int optionValue(String label, List<String> choices) {
            String v = prefs.get(label);
            if (v == null) {
                v = defaultSetting(label);
            }
            return v == null ? 0 : Math.max(0, choices.indexOf(v));
        }

        @Override
        public int input(fov.gs.data.GameMenus.Page page, String text) {
            if (text.equals("god") || text.equals("giveall")) {
                menu.close();                          // codes du moteur, pas du jeu
                if (text.equals("god")) {
                    toggleGod();
                } else {
                    giveAll();
                }
                return -1;
            }
            int index = gameMenus.codes().indexOf(text);
            if (index < 0) {
                System.out.println("Code inconnu : « " + text + " »");
                return -2;
            }
            menu.close();
            applyCode(index, text);
            return -1;
        }

        @Override
        public String keyName(String label) {
            String mapping = KEY_ACTIONS.get(label);
            Integer code = mapping == null ? null : boundKeys.get(mapping);
            return code == null ? "-" : com.jme3.input.KeyNames.getName(code).toLowerCase(Locale.ROOT);
        }

        @Override
        public void rebind(String label, int keyCode) {
            String mapping = KEY_ACTIONS.get(label);
            if (mapping == null) {
                return;
            }
            Integer old = boundKeys.get(mapping);
            if (old != null && inputManager.hasMapping(mapping)) {
                inputManager.deleteTrigger(mapping, new KeyTrigger(old));
            }
            inputManager.addMapping(mapping, new KeyTrigger(keyCode));
            boundKeys.put(mapping, keyCode);
            prefs.set("touche." + mapping, Integer.toString(keyCode));
        }

        @Override
        public void moved() {
            playCommon(LevelMap.CommonSound.MENU_MOVE);
        }

        @Override
        public void validated() {
            playCommon(LevelMap.CommonSound.MENU_SELECT);
        }

        @Override
        public void shown(fov.gs.data.GameMenus.Page page) {
            playCommon(LevelMap.CommonSound.MENU);
            // « view area blueprint » ($5BB0A) : plan de la station, niveau courant qui pulse
            if (page.index() == fov.gs.data.GameMenus.BLUEPRINT && stage != null) {
                if (liftScreen == null) {
                    liftScreen = new LiftScreen(assetManager, cam.getWidth(), cam.getHeight());
                    guiNode.attachChild(liftScreen.node());
                }
                liftScreen.setLevel(level);
                liftScreen.show(stage, Integer.parseInt(level.number(), 16));
            } else if (liftScreen != null && liftMenu == null) {
                liftScreen.hide();
            }
        }

        @Override
        public void closed() {
            playCommon(LevelMap.CommonSound.MENU_CLOSE);
            menuCloseT = -1;
            if (liftScreen != null && liftMenu == null) {
                liftScreen.hide();
            }
            if (backdrop != null && !paused) {
                backdrop.show(false);
            }
            if (!paused) {
                flyCam.setEnabled(true);
            }
        }
    }

    /** Commande du jeu (libelle des ecrans « player control ») -> action du moteur. */
    private static final java.util.Map<String, String> KEY_ACTIONS = java.util.Map.ofEntries(
            java.util.Map.entry("turnleft:", com.jme3.input.CameraInput.FLYCAM_LEFT),
            java.util.Map.entry("turnright:", com.jme3.input.CameraInput.FLYCAM_RIGHT),
            java.util.Map.entry("forwards:", "Avancer"),
            java.util.Map.entry("backwards:", "Reculer"),
            java.util.Map.entry("fire:", "Tirer"),
            java.util.Map.entry("run:", "Courir"),
            java.util.Map.entry("operate door:", "Ouvrir"),
            java.util.Map.entry("strafe left:", "Gauche"),
            java.util.Map.entry("strafe right:", "Droite"),
            java.util.Map.entry("launch probe:", "Sonde"),
            java.util.Map.entry("look behind:", "Derriere"),
            java.util.Map.entry("select bag1:", "Emplacement0"),
            java.util.Map.entry("select bag2:", "Emplacement1"),
            java.util.Map.entry("select bag3:", "Emplacement2"));

    /** Touche principale de chaque action (affichee dans les menus, remplacee par les choix). */
    private final java.util.Map<String, Integer> boundKeys = new java.util.HashMap<>(java.util.Map.ofEntries(
            java.util.Map.entry(com.jme3.input.CameraInput.FLYCAM_LEFT, KeyInput.KEY_LEFT),
            java.util.Map.entry(com.jme3.input.CameraInput.FLYCAM_RIGHT, KeyInput.KEY_RIGHT),
            java.util.Map.entry("Avancer", KeyInput.KEY_UP),
            java.util.Map.entry("Reculer", KeyInput.KEY_DOWN),
            java.util.Map.entry("Tirer", KeyInput.KEY_RMENU),
            java.util.Map.entry("Courir", KeyInput.KEY_RSHIFT),
            java.util.Map.entry("Ouvrir", KeyInput.KEY_SPACE),
            java.util.Map.entry("Gauche", KeyInput.KEY_Q),
            java.util.Map.entry("Droite", KeyInput.KEY_D),
            java.util.Map.entry("Sonde", KeyInput.KEY_DELETE),
            java.util.Map.entry("Derriere", KeyInput.KEY_BACKSLASH),
            java.util.Map.entry("Emplacement0", KeyInput.KEY_F1),
            java.util.Map.entry("Emplacement1", KeyInput.KEY_F2),
            java.util.Map.entry("Emplacement2", KeyInput.KEY_F3)));

    /** Fichier de langue (suffixe des StageNN) d'un nom de langue du menu, ou null. */
    private String languageFile(String name) {
        String n = name.equals("portuguese") ? "Portugues"
                : name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return n.isEmpty() || !Files.exists(data.resolve("Stage01." + n)) ? null : n;
    }

    private void setLanguage(String lang) {
        language = lang;
        prefs.set("langue", lang);
        try {
            stage = StageFile.forLevel(data, level.number(), language);
        } catch (IOException | RuntimeException e) {
            System.err.println("Langue " + lang + " illisible : " + e.getMessage());
        }
    }

    /** Valeur par defaut d'un reglage (texte du jeu). */
    private static String defaultSetting(String label) {
        return switch (label) {
            case "multitask:" -> "multitask on";
            case "brightness:" -> "default";
            case "buffering:" -> "double";
            case "audio:" -> "audio on";
            case "channels:" -> "8";
            case "volume:" -> "100 percent";
            case "cd music:" -> "cd music off";
            case "always run:" -> "always run off";
            case "difficulty:" -> "normal";
            case "laser sight:" -> "laser sight off";
            case "ammo display:" -> "ammo display on";
            case "weapon display" -> "weapon display on";
            case "mouse control:" -> "enabled";
            case "sensitivity factor:" -> "1.0";
            case "control method:" -> "normal";
            case "window size:" -> "320-250";
            case "floor and ceiling:" -> "high detail mapping";
            case "gfx mode:" -> "graphics card";
            default -> null;
        };
    }

    private boolean ammoDisplay = true;

    /**
     * Effet d'un reglage dans le moteur. Ceux propres a l'Amiga (multitache, double tampon,
     * voies audio, mode graphique, musique CD absente) sont seulement retenus.
     */
    private void applySetting(String label, String value) {
        switch (label) {
            case "audio:" -> listener.setVolume(value.endsWith("on") ? volumeFactor() : 0f);
            case "volume:" -> {
                if (!"audio off".equals(prefs.get("audio:"))) {
                    listener.setVolume(volumeFactor());
                }
            }
            case "brightness:" -> {
                if (shadeFilter != null) {
                    shadeFilter.setBrightness("default".equals(value) ? 0f : Float.parseFloat(value));
                }
            }
            case "always run:" -> {
                if (movement != null) {
                    movement.setAlwaysRun(value.endsWith("on"));
                }
            }
            case "ammo display:" -> {
                ammoDisplay = value.endsWith("on");
                updateHealth();
            }
            case "weapon display" -> {
                if (weaponView != null) {
                    weaponView.node().setCullHint(value.endsWith("on")
                            ? com.jme3.scene.Spatial.CullHint.Inherit : com.jme3.scene.Spatial.CullHint.Always);
                }
            }
            case "mouse control:", "sensitivity factor:" -> {
                boolean on = !"disabled".equals(prefs.get("mouse control:"));
                float f = 1f;
                try {
                    f = Float.parseFloat(prefs.get("sensitivity factor:") == null ? "1.0" : prefs.get("sensitivity factor:"));
                } catch (NumberFormatException e) {
                    f = 1f;
                }
                flyCam.setRotationSpeed(on ? f : 0f);
            }
            default -> {
            }
        }
    }

    private float volumeFactor() {
        String v = prefs.get("volume:");
        try {
            return v == null ? 1f : Integer.parseInt(v.substring(0, 3)) / 100f;
        } catch (RuntimeException e) {
            return 1f;
        }
    }

    /** Reglages enregistres, appliques au lancement ; touches redefinies. */
    private void applyPreferences() {
        for (String k : prefs.keys()) {
            if (k.startsWith("touche.")) {
                String mapping = k.substring(7);
                try {
                    int code = Integer.parseInt(prefs.get(k));
                    Integer old = boundKeys.get(mapping);
                    if (old != null && inputManager.hasMapping(mapping)) {
                        inputManager.deleteTrigger(mapping, new KeyTrigger(old));
                    }
                    inputManager.addMapping(mapping, new KeyTrigger(code));
                    boundKeys.put(mapping, code);
                } catch (NumberFormatException e) {
                    // touche illisible : on garde celle par defaut
                }
            } else if (k.equals("langue") && System.getProperty("gs.langue") == null) {
                language = prefs.get(k);
            } else {
                applySetting(k, prefs.get(k));
            }
        }
    }

    /** Codes de triche actifs. */
    private boolean cheatAmmo;
    private boolean cheatDamage;
    private boolean cheatRapid;
    private boolean cheatGod;

    /**
     * Code tape dans « level code » ($600A2 et suivants), repere par son rang dans la liste
     * de l'executable : codes de niveau, et ceux des codes de triche que le moteur reproduit.
     */
    private void applyCode(int index, String text) {
        int lv = fov.gs.data.GameMenus.levelOfCode(index);
        if (lv >= 0) {
            String name = String.format(Locale.ROOT, "%02X", lv);
            if (!Files.exists(data.resolve("Level" + name + ".Map"))) {
                System.out.println("Code de niveau « " + text + " » : niveau " + name + " absent de la publication");
                return;
            }
            try {
                System.out.println("Code de niveau « " + text + " » : niveau " + name);
                enterLevel(Level.load(data, name), 0);
            } catch (IOException e) {
                System.err.println("Niveau " + name + " illisible : " + e.getMessage());
            }
            return;
        }
        String effect = switch (index) {
            case 0 -> {                                   // munitions 0x7CFF pour toutes les armes
                cheatAmmo = true;
                for (int i = 0; i < 32; i++) {
                    ammo.put(i, 0x7CFF);
                }
                yield "munitions";
            }
            case 1 -> {                                   // degats 0x3FFF
                cheatDamage = true;
                yield "degats maximaux";
            }
            case 2 -> {                                   // exec ColdReboot : le jeu redemarrait l'Amiga
                stop();
                yield "sortie";
            }
            case 6 -> {                                   // +0x58 du joueur = 10 : les yeux au ras du sol
                eyeBase = 10;                         // et +0x40 = 0xF5 ($601E4)
                bobAmplitude = 0xF5;
                yield "yeux au ras du sol";
            }
            case 8 -> {                                   // bits 4 et 2 de +0x25 du joueur effaces
                cheatGod = true;
                yield "ni tirs ni souffles ne touchent le joueur";
            }
            case 9 -> {                                   // delai de tir 3 ticks
                cheatRapid = true;
                yield "tir rapide";
            }
            case 10 -> {
                scene.setEnemiesFrozen(true);
                yield "ennemis figes";
            }
            case 11 -> {
                scene.setEnemiesFrozen(false);
                yield "ennemis relances";
            }
            case 13 -> {                                  // script du niveau efface
                levelScript = null;
                yield "script du niveau coupe";
            }
            case 14 -> {                                  // +0x32 du joueur : tous les objets permis
                bodyItems = 0xFFFFFFFFL;
                yield "tous les objets permis";
            }
            case 21 -> {                                  // +0x3C du joueur : course 0xA0
                movement.setBodySpeeds(movementWalk(), 0xA0);
                yield "course rapide";
            }
            default -> null;
        };
        System.out.println("Code « " + text + " » : " + (effect == null ? "reconnu, effet pas encore reproduit" : effect));
        updateHealth();
    }

    /** Vitesse de marche (+0x3A) du corps incarne. */
    private int movementWalk() {
        try {
            return level.objects().enemyType(0x900 + (body - 1) * 0x40).word(0x3A);
        } catch (RuntimeException e) {
            return PlayerMovement.REFERENCE_WALK;
        }
    }

    /** Arme modifiee par les codes de triche (degats, cadence). */
    private fov.gs.data.HandWeapons.Weapon cheated(fov.gs.data.HandWeapons.Weapon w) {
        if (w == null || !cheatDamage && !cheatRapid) {
            return w;
        }
        return new fov.gs.data.HandWeapons.Weapon(w.item(), cheatDamage ? 0x3FFF : w.damage(),
                cheatRapid ? 3 : w.delay(), w.ammo(), w.magazine(), w.reload(), w.speed(), w.lifetime(),
                w.energyDamage(), w.consumable(), w.unlimited(), w.angle(), w.trailPeriod(), w.trailLimit(),
                w.fizzles(), w.noise());
    }

    /**
     * Oublie la partie ($507B0) : inventaire, munitions, corps, variables des scripts, etat des
     * niveaux. Le jeu le fait aussi en passant a une autre etape (dizaine du niveau, $5EF4E).
     */
    private void resetProgress() {
        if (scene != null) {
            scene.stopAllAmbient();
        }
        level = null;                                  // rememberLevel ne doit plus rien garder
        scene = null;
        memory.clear();
        stageMemory.clear();
        knownCells.clear();
        java.util.Arrays.fill(scriptVars, 0);
        scriptLong[0] = 0;
        inventory.clear();
        ammo.clear();
        selected = 0;
        energy = 0;
        bodyWeapon = -1;
        fullHealth = true;
    }

    /** Entre dans un niveau ; tout est remis a zero si l'etape change ($5EF4E). */
    private void enterLevel(Level lvl, int arrival) {
        if (level != null && lvl.number().charAt(0) != level.number().charAt(0)) {
            System.out.println("Nouvelle etape : inventaire, munitions et corps remis a zero");
            resetProgress();
        }
        showLevel(lvl, arrival);
    }

    /** « quit game » : nouvelle partie au premier niveau, etat remis a zero. */
    private void newGame() {
        try {
            resetProgress();
            checkpointSaved = false;
            showLevel(Level.load(data, "01"));
        } catch (IOException e) {
            System.err.println("Nouvelle partie impossible : " + e.getMessage());
        }
    }

    private void setMessage(String text, int table) {
        if (text.equals(messageText.getText()) && (messageView == null || text.equals(messageView.getText()))) {
            return;                                    // redemande a chaque image par les scripts
        }
        messageText.setText(text);
        if (messageView != null) {
            messageView.setText(text, table);
        }
    }

    /** Table de couleur des messages que le moteur affiche lui-meme (fiches : en-tete +0x3C). */
    private int infoTable() {
        return level == null ? 1 : level.map().infoTextTable();
    }
    private float messageT;
    /** Duree minimale d'un message ponctuel devant un message repete en boucle. */
    private static final float MESSAGE_HOLD = 3f;
    private float messageShownAt = -100f;
    private final java.util.Map<Integer, Float> lastRequest = new java.util.HashMap<>();
    private final java.util.Set<Integer> reportedActions = new java.util.HashSet<>();
    /** Corps incarne : numero 1 = ennemi 0x900 (en-tete du niveau +0x48). */
    private int body;
    /** Objets que le corps peut utiliser : bit n = objet d'inventaire n (fiche +0x32). */
    private long bodyItems = 0xFFFFFFFFL;
    private HandWeaponView weaponView;
    /** Interface a la police d'origine ; sinon la ligne de texte de secours. */
    private Hud hudView;
    /** Arme du corps incarne (objet d'inventaire 0-31), -1 = a lire dans le niveau. */
    private int bodyWeapon = -1;
    /** Emplacement choisi : 0 = arme du corps, 1 a 3 = inventaire (touches 1 a 4). */
    private int selected;
    private float walkSeconds = Float.parseFloat(System.getProperty("gs.walk", "0"));
    private int frames;

    /** Lance sans numero de niveau : l'ouverture du jeu est jouee avant le premier niveau. */
    private static boolean startedWithoutLevel;

    private Main(Path data, List<String> levels, Level level, Path shot) {
        this.data = data;
        this.levels = levels;
        this.level = level;
        this.shot = shot;
    }

    public static void main(String[] args) throws IOException {
        String number = args.length > 0 ? String.format(Locale.ROOT, "%02d", Integer.parseInt(args[0])) : "01";
        startedWithoutLevel = args.length == 0;
        Path data = args.length > 1 ? Path.of(args[1]) : findData();
        if (data == null) {
            return;                                        // le joueur a quitte le lanceur
        }
        System.out.println("Donnees du jeu : " + data);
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

    /**
     * Lanceur commun (amiga-port-kit) : logo du studio, recherche des fichiers du jeu, sinon
     * import des archives Aminet, d'un dossier deja installe, ou telechargement. Les
     * installations faites par les versions precedentes du moteur sont reprises telles quelles.
     */
    private static Path findData() {
        PortConfig config;
        try {
            config = PortConfig.locate(Main.class.getClassLoader());
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
        DataDirs base = DataDirs.desktop(config);
        List<Path> search = new ArrayList<>(base.search());
        Path old = GameSave.defaultFile().getParent();
        search.add(old.resolve("jeu"));                    // ancienne installation (archives d'Aminet)
        try {
            Path chosen = old.resolve("donnees.txt");      // ancien dossier choisi par le joueur
            if (Files.exists(chosen)) {
                search.add(Path.of(Files.readString(chosen).strip()));
            }
        } catch (IOException | RuntimeException e) {
            // fichier illisible : on s'en passe
        }
        search.add(DEV_DATA.toAbsolutePath().normalize());
        DiskSet set = PortLauncher.launch(config, PortLauncher.Options.defaults()
                .withDirs(new DataDirs(base.storage(), search)).withExitOnQuit(false));
        return set == null ? null : set.root().orElse(null);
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
        messageText = new BitmapText(guiFont);
        messageText.setColor(new ColorRGBA(1f, 0.85f, 0.4f, 1f));
        messageText.setLocalTranslation(cam.getWidth() * 0.2f, cam.getHeight() - 60, 0);
        guiNode.attachChild(messageText);
        healthText = new BitmapText(guiFont);
        healthText.setColor(ColorRGBA.Green);
        healthText.setLocalTranslation(8, 30, 0);
        guiNode.attachChild(healthText);
        try {
            hands = fov.gs.data.HandWeapons.read(data);
            if (hands != null) {
                weaponView = new HandWeaponView(hands, assetManager, cam.getWidth(), cam.getHeight());
                guiNode.attachChild(weaponView.node());
            } else {
                System.err.println("Fichiers Winsiz absents : pas d'arme en main");
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Armes en main illisibles : " + e.getMessage());
        }
        try {
            fov.gs.data.HudFont font = fov.gs.data.HudFont.read(data);
            if (font != null) {
                hudView = new Hud(font, assetManager, cam.getWidth(), cam.getHeight());
                guiNode.attachChild(hudView.node());
                try {
                    backdrop = new Backdrop(fov.gs.data.MenuBackdrop.read(data), assetManager,
                            cam.getWidth(), cam.getHeight());
                    backdrop.setLevel(level.alpha(), level.palette(), level.map().menuBackdropTable());
                    guiNode.attachChild(backdrop.node());
                } catch (IOException | RuntimeException e) {
                    System.err.println("Fond des menus illisible : " + e.getMessage());
                }
                try {
                    gameMenus = fov.gs.data.GameMenus.readIfPresent(data);
                } catch (IOException e) {
                    gameMenus = null;
                }
                if (gameMenus != null) {
                    glyphs = new GlyphPainter(font, assetManager, cam.getHeight());
                    glyphs.setLevel(level.alpha(), level.palette());
                    menu = new MenuScreen(gameMenus, glyphs, new MenuActions(), cam.getWidth(), cam.getHeight());
                    menu.setTables(infoTable(), menuCursor(level), assetManager);
                    menu.setAdditiveText(level.alpha().hasTrueColor());
                    guiNode.attachChild(menu.node());
                }
                messageView = new MessageView(font, assetManager, cam.getWidth(), cam.getHeight());
                messageView.setLevel(level.alpha(), level.palette());
                guiNode.attachChild(messageView.node());
                messageText.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
                healthText.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Police de l'interface illisible : " + e.getMessage());
        }

        showLevel(level, Integer.getInteger("gs.arrivee", 0));   // essais : cabine d'arrivee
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
        if (!"off".equals(System.getProperty("gs.physique"))) {
            // collisions du joueur par le moteur physique de jME (Bullet)
            com.jme3.bullet.BulletAppState bullet = new com.jme3.bullet.BulletAppState();
            stateManager.attach(bullet);
            physics = new PhysicsLevel(bullet.getPhysicsSpace(), PlayerMovement.RADIUS);
            physics.setScene(scene);
            movement.setPhysics(physics);
        }
        applyBodySpeeds();
        inputManager.addMapping("Ouvrir", new KeyTrigger(KeyInput.KEY_SPACE), new KeyTrigger(KeyInput.KEY_E));
        inputManager.addMapping("NiveauSuivant", new KeyTrigger(KeyInput.KEY_PGDN));
        inputManager.addMapping("NiveauPrecedent", new KeyTrigger(KeyInput.KEY_PGUP));
        inputManager.addMapping("Partir", new KeyTrigger(KeyInput.KEY_RETURN));
        // touches du manuel : Suppr (sonde), Alt droite (tir) ; B, clics et Ctrl en plus
        inputManager.addMapping("Sonde", new KeyTrigger(KeyInput.KEY_DELETE), new KeyTrigger(KeyInput.KEY_B),
                new com.jme3.input.controls.MouseButtonTrigger(
                com.jme3.input.MouseInput.BUTTON_RIGHT));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (pressed && outro == null) {
                probe();
            }
        }, "Sonde");
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (pressed && liftMenu != null) {
                moveLiftChoice(name.equals("Avancer") ? -1 : 1);
            }
        }, "Avancer", "Reculer");
        inputManager.addMapping("Sauver", new KeyTrigger(KeyInput.KEY_F5));
        inputManager.addMapping("Reprendre", new KeyTrigger(KeyInput.KEY_F9));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (pressed && outro == null) {
                if (name.equals("Sauver")) {
                    saveGame("F5");
                } else {
                    loadGame();
                }
            }
        }, "Sauver", "Reprendre");
        // menus du jeu : le clavier va au menu ouvert, avant les commandes du jeu
        inputManager.addRawInputListener(new com.jme3.input.RawInputListener() {
            @Override
            public void onKeyEvent(com.jme3.input.event.KeyInputEvent evt) {
                if (menu != null && menu.isOpen()) {
                    if (evt.isPressed() && !evt.isRepeating()) {
                        menu.key(evt.getKeyCode(), evt.getKeyChar());
                    }
                    evt.setConsumed();
                }
            }

            @Override
            public void beginInput() {
            }

            @Override
            public void endInput() {
            }

            @Override
            public void onJoyAxisEvent(com.jme3.input.event.JoyAxisEvent evt) {
            }

            @Override
            public void onJoyButtonEvent(com.jme3.input.event.JoyButtonEvent evt) {
            }

            @Override
            public void onMouseMotionEvent(com.jme3.input.event.MouseMotionEvent evt) {
            }

            @Override
            public void onMouseButtonEvent(com.jme3.input.event.MouseButtonEvent evt) {
                if (menu != null && menu.isOpen()) {
                    evt.setConsumed();
                }
            }

            @Override
            public void onTouchEvent(com.jme3.input.event.TouchEvent evt) {
            }
        });
        // Echap : menu du jeu ($4F79C, ecran 37) ; Echap + ~ : sortie rapide (manuel)
        if (inputManager.hasMapping(INPUT_MAPPING_EXIT)) {
            inputManager.deleteMapping(INPUT_MAPPING_EXIT);
        }
        inputManager.addMapping("MenuJeu", new KeyTrigger(KeyInput.KEY_ESCAPE));
        inputManager.addMapping("Tilde", new KeyTrigger(KeyInput.KEY_GRAVE));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (name.equals("Tilde")) {
                tildeHeld = pressed;
                return;
            }
            if (!pressed) {
                return;
            }
            if (tildeHeld || menu == null) {
                stop();                                // sortie rapide, ou pas de menus
            } else if (liftMenu != null) {
                closeLiftMenu();
            } else if (!paused) {
                openMenu(fov.gs.data.GameMenus.ESCAPE);
            }
        }, "MenuJeu", "Tilde");
        // plan portable : Verr. Maj ; pave + / - taille ; Ctrl + pave + / - luminosite (manuel)
        inputManager.addMapping("Plan", new KeyTrigger(KeyInput.KEY_CAPITAL), new KeyTrigger(KeyInput.KEY_TAB));
        inputManager.addMapping("PlanPlus", new KeyTrigger(KeyInput.KEY_ADD));
        inputManager.addMapping("PlanMoins", new KeyTrigger(KeyInput.KEY_SUBTRACT));
        inputManager.addMapping("Ctrl", new KeyTrigger(KeyInput.KEY_LCONTROL), new KeyTrigger(KeyInput.KEY_RCONTROL));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (name.equals("Ctrl")) {
                ctrlHeld = pressed;
                return;
            }
            if (!pressed || mapOverlay == null) {
                return;
            }
            switch (name) {
                case "Plan" -> mapOverlay.toggle();
                case "PlanPlus" -> {
                    if (ctrlHeld) {
                        mapOverlay.luminance(1);
                    } else {
                        mapOverlay.resize(1);
                    }
                }
                default -> {
                    if (ctrlHeld) {
                        mapOverlay.luminance(-1);
                    } else {
                        mapOverlay.resize(-1);
                    }
                }
            }
        }, "Plan", "PlanPlus", "PlanMoins", "Ctrl");
        // debogage : F11 mode dieu, F12 give all ; molette : objet suivant / precedent
        inputManager.addMapping("Dieu", new KeyTrigger(KeyInput.KEY_F11));
        inputManager.addMapping("ToutDonner", new KeyTrigger(KeyInput.KEY_F12));
        inputManager.addMapping("ObjetSuivant", new com.jme3.input.controls.MouseAxisTrigger(com.jme3.input.MouseInput.AXIS_WHEEL, true));
        inputManager.addMapping("ObjetPrecedent", new com.jme3.input.controls.MouseAxisTrigger(com.jme3.input.MouseInput.AXIS_WHEEL, false));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (!pressed || outro != null) {
                return;
            }
            switch (name) {
                case "Dieu" -> toggleGod();
                case "ToutDonner" -> giveAll();
                case "ObjetSuivant" -> cycleSlot(1);
                default -> cycleSlot(-1);
            }
        }, "Dieu", "ToutDonner", "ObjetSuivant", "ObjetPrecedent");
        // pause (F10) avec le texte de l'executable ; regarder derriere soi (antislash, tenue)
        inputManager.addMapping("Pause", new KeyTrigger(KeyInput.KEY_F10), new KeyTrigger(KeyInput.KEY_PAUSE));
        inputManager.addMapping("Derriere", new KeyTrigger(KeyInput.KEY_BACKSLASH));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (name.equals("Pause")) {
                if (pressed && outro == null && briefing == null && anim == null) {
                    setPaused(!paused);
                }
            } else if (pressed != lookingBack && !paused) {
                lookingBack = pressed;
                cam.setRotation(new Quaternion().fromAngleAxis(FastMath.PI, Vector3f.UNIT_Y).multLocal(cam.getRotation()));
            }
        }, "Pause", "Derriere");
        // touche Help de l'Amiga ($4F8E4) : H ou Inser ; avec Maj, la fiche du corps incarne
        inputManager.addMapping("Aide", new KeyTrigger(KeyInput.KEY_H), new KeyTrigger(KeyInput.KEY_INSERT));
        inputManager.addMapping("Maj", new KeyTrigger(KeyInput.KEY_LSHIFT), new KeyTrigger(KeyInput.KEY_RSHIFT));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (name.equals("Aide")) {
                helpHeld = pressed;
                helpT = 0;
                if (!pressed) {
                    setMessage("", -1);
                }
            } else {
                shiftHeld = pressed;
            }
        }, "Aide", "Maj");
        int[][] slotKeys = {{KeyInput.KEY_F1, KeyInput.KEY_1}, {KeyInput.KEY_F2, KeyInput.KEY_2},
            {KeyInput.KEY_F3, KeyInput.KEY_3}};
        for (int i = 0; i < slotKeys.length; i++) {
            final int slot = i;
            inputManager.addMapping("Emplacement" + i, new KeyTrigger(slotKeys[i][0]), new KeyTrigger(slotKeys[i][1]));
            inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
                if (pressed && outro == null) {
                    select(slot);
                }
            }, "Emplacement" + i);
        }
        inputManager.addMapping("Tirer", new com.jme3.input.controls.MouseButtonTrigger(
                com.jme3.input.MouseInput.BUTTON_LEFT), new KeyTrigger(KeyInput.KEY_LCONTROL),
                new KeyTrigger(KeyInput.KEY_RMENU));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            fireHeld = pressed;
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
            if (briefing != null) {
                if (!name.startsWith("Niveau")) {
                    briefing.skip();
                }
                return;
            }
            if (anim != null) {
                if (!name.startsWith("Niveau")) {
                    anim.skip();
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
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> enterHeld = pressed, "Partir");
        // essai : tirer N fois droit devant, a la cadence de l'arme
        applyPreferences();                            // apres toutes les commandes : touches redefinies
        firesLeft = Integer.getInteger("gs.fire", 0);
        // essai : prendre la k-ieme destination de l'ascenseur ou l'on se trouve
        String liftProp = System.getProperty("gs.lift");
        if (liftProp != null) {
            tryLiftTerminal();
            if (liftMenu != null) {
                liftChoice = Math.min(Integer.parseInt(liftProp), liftMenu.size() - 1);
                System.out.println("Essai : destination " + liftChoice + " sur " + liftMenu);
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
        String probeCells = System.getProperty("gs.cells");
        if (probeCells != null) {
            // essais : etat des cases d'une colonne (x) entre deux rangees
            String[] c = probeCells.split(",");
            int x = Integer.parseInt(c[0]);
            for (int z = Integer.parseInt(c[1]); z <= Integer.parseInt(c[2]); z++) {
                LevelScene.Door d = scene.doorAt(z * LevelMap.WIDTH + x);
                System.out.printf(Locale.ROOT, "case (%d,%d) : grille %04x franchissable %b porte %s%n", x, z,
                        level.map().wallCell(x, z), scene.isWalkable(x, z),
                        d == null ? "-" : d.state() + (d.locked ? " verrouillee" : "") + " cases " + d.cells);
            }
        }
        if (System.getProperty("gs.code") != null && gameMenus != null) {
            String c = System.getProperty("gs.code");                // essais : code tape dans « level code »
            applyCode(gameMenus.codes().indexOf(c), c);
        }
        if (Boolean.getBoolean("gs.giveall")) {
            giveAll();
        }
        if (Integer.getInteger("gs.arme") != null) {
            // essais : prendre en main l'objet n de l'inventaire (apres « give all »)
            int slot = inventory.indexOf(fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT + Integer.getInteger("gs.arme"));
            if (slot >= 0) {
                select(slot + 1);
            }
        }
        if (Boolean.getBoolean("gs.laser")) {
            prefs.set("laser sight:", "laser sight on");            // essais : viseur laser (non enregistre)
        }
                if (Boolean.getBoolean("gs.map") && mapOverlay != null) {
            mapOverlay.toggle();                                     // essais : plan ouvert
        }
                if (System.getProperty("gs.menu") != null) {
            openMenu(Integer.getInteger("gs.menu", 0));      // essais : ecran de menu du jeu
        }
        if (Boolean.getBoolean("gs.liftmenu")) {
            tryLiftTerminal();
        }
        if (Boolean.getBoolean("gs.takeover")) {
            LevelScene.EnemyActor e = scene.enemyNear(cam.getLocation(), 40f);
            if (e != null) {
                bodyPos.set(cam.getLocation());
                e.stunT = LevelScene.STUN_SECONDS;
                takeOver(e);
            }
        }
        if (Boolean.getBoolean("gs.intro") || System.getProperty("gs.intro") == null && startedWithoutLevel
                && shot == null) {
            startIntro();
        }
        if (Boolean.getBoolean("gs.load")) {
            loadGame();
        }
        if (Boolean.getBoolean("gs.save")) {
            saveGame("essai");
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
        rememberLevel();
        if (sceneRoot != null) {
            rootNode.detachChild(sceneRoot);
        }
        if (scene != null) {
            scene.stopAllAmbient();
        }
        if (fpp != null) {
            viewPort.removeProcessor(fpp);
            fpp = null;
        }
        level = lvl;
        scene = new LevelScene(lvl, assetManager);
        shadeFilter = "off".equals(System.getProperty("gs.shade")) ? null
                : new ShadeFilter(lvl.map(), lvl.alpha(), lvl.palette());
        scene.setShade(shadeFilter);
        try {
            stage = StageFile.forLevel(data, lvl.number(), language);
            java.util.Set<Integer> cells = new java.util.HashSet<>(fov.gs.data.LevelScript.wallCells(stage.stageScript()));
            cells.addAll(fov.gs.data.LevelScript.wallCells(stage.levelScript(Integer.parseInt(lvl.number(), 16))));
            scene.setScriptCells(cells);
        } catch (IOException | RuntimeException e) {
            stage = null;
            System.err.println("Fichier d'etape illisible : " + e.getMessage());
        }
        long t0 = System.nanoTime();
        sceneRoot = scene.build();
        rootNode.attachChild(sceneRoot);
        scene.setSounds(new Sounds(lvl.samples(), sceneRoot));
        if (!"off".equals(System.getProperty("gs.reverb")) && audioRenderer != null) {
            // le jeu mixe ses sons sans effet de salle ; jME (OpenAL EFX) ajoute la reverberation
            // de couloirs metalliques
            try {
                audioRenderer.setEnvironment(new com.jme3.audio.Environment(com.jme3.audio.Environment.Dungeon));
            } catch (RuntimeException e) {
                System.err.println("Reverberation indisponible : " + e.getMessage());
            }
        }
        System.out.printf(Locale.ROOT, "Niveau %s construit en %d ms : %s%n", lvl.number(),
                (System.nanoTime() - t0) / 1_000_000, scene.stats());

        if (!"off".equals(System.getProperty("gs.shade"))) {
            // assombrissement a la distance calcule comme le jeu (en-tete du niveau, $5E626)
            fpp = new FilterPostProcessor(assetManager);
            fpp.addFilter(shadeFilter);
            if (lvl.alpha().hasTrueColor()) {
                fpp.addFilter(new GlassFilter());          // sprites de la table 15 en 24 bits, apres l'ombrage
            }
            // sprites a table (fumee, flammes) : assombris a leur distance puis melanges au
            // decor deja assombri, comme le jeu, et non assombris a la distance du mur derriere
            fpp.addFilter(new com.jme3.post.filters.TranslucentBucketFilter());
            if (!"off".equals(System.getProperty("gs.bloom"))) {
                // lueur des lampes, halos et explosions : dans le jeu, des tables d'eclaircissement
                // (LevelNN.Alpha) ; ici le halo de jME sur les pixels les plus clairs, apres l'ombrage
                com.jme3.post.filters.BloomFilter bloom =
                        new com.jme3.post.filters.BloomFilter(com.jme3.post.filters.BloomFilter.GlowMode.Scene);
                bloom.setExposureCutOff(0.72f);
                bloom.setExposurePower(4f);
                bloom.setBloomIntensity(1.1f);
                bloom.setBlurScale(1.4f);
                bloom.setDownSamplingFactor(2f);
                fpp.addFilter(bloom);
            }
            viewPort.addProcessor(fpp);
        }
        // apres les filtres : la vue telle qu'affichee, pour l'ecran de mort
        viewPort.removeProcessor(deathCapture);
        viewPort.addProcessor(deathCapture);
        if (messageView != null) {
            messageView.setLevel(lvl.alpha(), lvl.palette());
        }
        if (shadeFilter != null && prefs.get("brightness:") != null) {
            applySetting("brightness:", prefs.get("brightness:"));     // nouveau filtre a chaque niveau
        }
        if (backdrop != null) {
            backdrop.setLevel(lvl.alpha(), lvl.palette(), lvl.map().menuBackdropTable());
        }
        if (mapOverlay == null) {
            mapOverlay = new MapOverlay(assetManager, cam.getWidth(), cam.getHeight());
            guiNode.attachChild(mapOverlay.node());
        }
        mapOverlay.setLevel(lvl, knownCells.get(lvl.number()));
        if (glyphs != null) {
            glyphs.setLevel(lvl.alpha(), lvl.palette());
            menu.setTables(lvl.map().infoTextTable(), menuCursor(lvl), assetManager);
            menu.setAdditiveText(lvl.alpha().hasTrueColor());
        }
        List<LevelMap.Start> arrivals = lvl.map().arrivals();
        LevelMap.Start at = arrivals.get(Math.min(arrival, arrivals.size() - 1));
        cam.setLocation(new Vector3f(at.x() / (float) LevelMap.CELL_UNITS, LevelScene.EYE_HEIGHT,
                at.z() / (float) LevelMap.CELL_UNITS));
        System.out.printf(Locale.ROOT, "Depart : case (%d,%d)%n", at.x() / LevelMap.CELL_UNITS, at.z() / LevelMap.CELL_UNITS);
        cam.setRotation(new Quaternion().fromAngles(0,
                LevelScene.yawDegrees(at.angle()) * FastMath.DEG_TO_RAD, 0));
        if (movement != null) {
            movement.setScene(scene);
            applyBodySpeeds();
            if (physics != null) {
                physics.setScene(scene);
            }
        }
        int strength = 100;
        try {
            strength = lvl.objects().enemyType(lvl.map().playerBody()).strength();
        } catch (RuntimeException e) {
            System.err.println("Corps du joueur illisible : " + e.getMessage());
        }
        // le corps garde ses blessures d'un niveau a l'autre ; la resistance n'est recalculee
        // qu'en changeant de corps ($5E9F0) : on garde les degats subis, a l'echelle du niveau
        int damage = fullHealth ? 0 : Math.max(0, maxHealth - health);
        maxHealth = Math.max(1, strength * Math.max(1, lvl.map().playerToughness()) * difficultyFactor());
        health = Math.max(1, maxHealth - damage);
        fullHealth = false;
        if (scene != null && hands != null) {
            scene.applyWeapons(hands);
        }
        respawnT = -1;
        if (deathScreen != null) {
            guiNode.detachChild(deathScreen.node());
            deathScreen = null;
        }
        scene.setPlayerHit(this::playerHit);
        scene.setPickupHandler(this::take);
        if (bodyWeapon < 0) {
            bodyWeapon = startWeapon(lvl);
            body = (lvl.map().playerBody() - 0x900) / 0x40 + 1;
            try {
                fov.gs.data.ObjectFrames.EnemyType et = lvl.objects().enemyType(lvl.map().playerBody());
                bodyItems = (long) et.word(0x32) << 16 | et.word(0x34);
            } catch (RuntimeException e) {
                bodyItems = 0xFFFFFFFFL;
            }
        }
        equip();
        updateHealth();
        closeLiftMenu();
        char stageDigit = lvl.number().charAt(0);
        if (lastStage != 0 && stageDigit != lastStage || Boolean.getBoolean("gs.briefing")) {
            startBriefing(stageDigit);
        }
        lastStage = stageDigit;
        shadeStart = lvl.map().shadeStart();
        loadScripts(lvl);
        GameSave.LevelMemory m = memory.get(lvl.number());
        if (m != null) {
            scene.restore(m.scene());
            if (m.script() != null && levelScript != null) {
                levelScript = new fov.gs.data.LevelScript(m.script(), scriptVars, scriptLong);
            }
        }
        byte[] st = stageMemory.get(lvl.number().substring(0, 1));
        if (st != null && stageScript != null) {
            stageScript = new fov.gs.data.LevelScript(st, scriptVars, scriptLong);
        }
        hud.setText("Genetic Species - niveau " + lvl.number() + "   |   ZQSD/WASD, souris, Espace ou E : ouvrir / "
                + "actionner, F : vol libre, Page suiv./prec. : niveau, Echap : quitter");
    }

    private void changeLevel(int step) {
        bodyWeapon = -1;
        fullHealth = true;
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
     * ou le terminal jaune d'une cabine d'ascenseur, qui ouvre le plan des destinations.
     */
    private void use() {
        if (liftMenu != null) {
            closeLiftMenu();                           // Espace a nouveau : on quitte l'ecran
            return;
        }
        // terminal vise ($52B8A) : bit 8 ascenseur, bit 9 menu du jeu, bit 10 mot de passe
        int attr = scene.wallAttributeAhead(cam.getLocation(), cam.getDirection(), SWITCH_REACH);
        if ((attr & 0x0100) != 0) {
            openLift(liftHere());
            return;
        }
        if ((attr & 0x0200) != 0) {
            openMenu(fov.gs.data.GameMenus.TERMINAL);
            return;
        }
        if ((attr & 0x0400) != 0) {
            openMenu(fov.gs.data.GameMenus.PASSWORD);
            return;
        }
        if (scene.openDoorsNear(cam.getLocation(), DOOR_REACH) == 0) {
            scene.useSwitchNear(cam.getLocation(), SWITCH_REACH);
        }
    }

    /**
     * Plan des destinations de la cabine {@code lift} ($5BB84) : la liste commence sur l'arret
     * courant ; sans liste ou sans cet arret, « this lift is out of order ». La liste des
     * cabines de depart des niveaux 01 et 11 contient la fin (0xFE), mais ces cabines n'ont
     * pas de terminal : seule celle du niveau 38 y mene.
     */
    private void openLift(int lift) {
        List<StageFile.Destination> stops = lift < 0 || stage == null ? List.of()
                : stage.destinations(Integer.parseInt(level.number(), 16), lift);
        for (int i = 0; i < stops.size(); i++) {
            if (stops.get(i).levelName().equals(level.number()) && stops.get(i).arrival() == lift) {
                liftMenu = stops;
                liftMenuLift = lift;
                liftChoice = i;
                flyCam.setEnabled(false);
                setMessage("", -1);
                messageT = 0;
                showLiftChoice();
                return;
            }
        }
        openMenu(fov.gs.data.GameMenus.LIFT_FAILURE);
    }

    /** Essais : se placer devant le terminal de la cabine et l'actionner. */
    private void tryLiftTerminal() {
        Vector3f from = cam.getLocation().clone();
        for (int a = 0; a < 360; a += 5) {
            Vector3f d = new Vector3f(FastMath.cos(a * FastMath.DEG_TO_RAD), 0, FastMath.sin(a * FastMath.DEG_TO_RAD));
            if ((scene.wallAttributeAhead(from, d, 5f) & 0x0100) != 0) {
                cam.setLocation(from.add(d.mult(1f)));
                cam.lookAtDirection(d, Vector3f.UNIT_Y);
                use();
                return;
            }
        }
        System.out.println("Essai : pas de terminal d'ascenseur dans cette cabine");
    }

    /** Ecran d'ascenseur sur la destination choisie ; haut / bas changent d'etage. */
    private void showLiftChoice() {
        StageFile.Destination d = liftMenu.get(liftChoice);
        liftText.setText((d.isEnd() ? "fin de la partie"
                : "niveau " + d.levelName() + (d.levelName().equals(level.number()) ? " (ici)" : ""))
                + "   [haut / bas : etage, Entree : partir, Espace : quitter]");
        if (liftScreen == null) {
            liftScreen = new LiftScreen(assetManager, cam.getWidth(), cam.getHeight());
            guiNode.attachChild(liftScreen.node());
        }
        liftScreen.setLevel(level);
        liftScreen.show(stage, d.level());
        if (backdrop != null) {
            backdrop.show(true);
        }
        // textes du jeu : « decklift selector » en haut, « destination » en bas (ecran 32)
        liftTitles.detachAllChildren();
        if (glyphs != null && gameMenus != null && gameMenus.page(fov.gs.data.GameMenus.LIFT_SELECTOR) != null) {
            if (liftTitles.getParent() == null) {
                liftTitles.setLocalTranslation(0, 0, 4);
                guiNode.attachChild(liftTitles);
            }
            float lh = glyphs.lineHeight();
            for (fov.gs.data.GameMenus.Line l : gameMenus.page(fov.gs.data.GameMenus.LIFT_SELECTOR).lines()) {
                String t = l.text().strip();
                if (!t.isEmpty()) {
                    glyphs.draw(liftTitles, t, (cam.getWidth() - glyphs.width(t)) / 2f,
                            cam.getHeight() - (l.y() + 1) * lh, infoTable(), 0);
                }
            }
            liftText.setText("");
        }
    }

    private final Node liftTitles = new Node("ascenseur : textes");

    /** Haut (-1) ou bas (+1) dans la liste de la cabine ($5BC66). */
    private void moveLiftChoice(int step) {
        int next = liftChoice + step;
        if (liftMenu == null || next < 0 || next >= liftMenu.size()) {
            return;
        }
        liftChoice = next;
        playCommon(LevelMap.CommonSound.LIFT);
        showLiftChoice();
    }

    /**
     * Hauteur des yeux du corps incarne : WORD +0x58 de sa fiche, de 0 (sol) a 255 (plafond)
     * ($547DA : horizon du rendu ; soldat 0xA0, face hugger 0x41 ; la sonde vole a 0x80).
     */
    /** Hauteur des yeux (+0x58 du corps, 1/256 de mur) et amplitude du balancement (+0x40). */
    private int eyeBase = 0x80;
    private int bobAmplitude;
    private final WalkBob bob = new WalkBob();

    private static float eyeOf(int v) {
        return LevelScene.WALL_HEIGHT * Math.max(1, Math.min(255, v)) / 256f;
    }

    /** Vitesses de marche et de course du corps incarne (fiche +0x3A / +0x3C). */
    private void applyBodySpeeds() {
        if (movement == null || level == null || body < 1) {
            return;
        }
        try {
            fov.gs.data.ObjectFrames.EnemyType et = level.objects().enemyType(0x900 + (body - 1) * 0x40);
            if (et.word(0x58) > 0) {
                eyeBase = et.word(0x58);
                bobAmplitude = et.word(0x40);
            }
            movement.setBodySpeeds(et.word(0x3A), et.word(0x3C));
        } catch (RuntimeException e) {
            // corps absent de ce niveau : vitesses inchangees
        }
    }

    /**
     * Viseur laser ($4FE40) : reglage « laser sight » et arme dont la fiche a +0x2C ; un point
     * au centre de l'ecran, sur ce que vise le joueur, a la hauteur 0x80 + (+0x2E) sur 256 ;
     * le pixel passe par la ligne 0x5F de la table 15 de LevelNN.Alpha.
     */
    private Geometry laserDot;
    /** Mode 24 bits : masque qui efface le vert et le bleu sous le point ($4FEDC). */
    private Geometry laserMask;

    private void updateLaser() {
        fov.gs.data.HandWeapons.Weapon w = heldWeapon();
        boolean on = "laser sight on".equals(prefs.get("laser sight:")) && w != null && hands != null
                && hands.weaponWord(w.item(), 0x2C) != 0 && !probing && (menu == null || !menu.isOpen());
        if (!on) {
            if (laserDot != null) {
                laserDot.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
            }
            if (laserMask != null) {
                laserMask.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
            }
            return;
        }
        float scale = cam.getHeight() / 250f;
        if (laserDot == null) {
            laserDot = new Geometry("viseur", new com.jme3.scene.shape.Quad(scale, scale));
            com.jme3.material.Material m = new com.jme3.material.Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            m.getAdditionalRenderState().setBlendMode(com.jme3.material.RenderState.BlendMode.PremultAlpha);
            laserDot.setMaterial(m);
            laserDot.setQueueBucket(com.jme3.renderer.queue.RenderQueue.Bucket.Gui);
            guiNode.attachChild(laserDot);
        }
        boolean trueColor = level.alpha().hasTrueColor();
        if (trueColor && laserMask == null) {
            laserMask = new Geometry("viseur-masque", new com.jme3.scene.shape.Quad(scale, scale));
            com.jme3.material.Material mm = new com.jme3.material.Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            mm.getAdditionalRenderState().setBlendMode(com.jme3.material.RenderState.BlendMode.Modulate);
            mm.setColor("Color", new ColorRGBA(1f, 0f, 0f, 1f));
            laserMask.setMaterial(mm);
            laserMask.setQueueBucket(com.jme3.renderer.queue.RenderQueue.Bucket.Gui);
            guiNode.attachChild(laserMask);
        }
        ColorRGBA c = new ColorRGBA(0.37f, 0f, 0f, 0.37f);
        if (trueColor) {
            // 24 bits ($4FEDC) : deux canaux mis a 0, le troisieme + $5F sature : le masque
            // garde le rouge seul, puis le point l'augmente de $5F (ajout : alpha nul)
            c = new ColorRGBA(0x5F / 255f, 0f, 0f, 0f);
            laserMask.setCullHint(com.jme3.scene.Spatial.CullHint.Inherit);
        } else if (level.alpha().exists(15)) {
            fov.gs.data.AlphaTables.Blend b = level.alpha().fit(15, 0x5F, level.palette());
            int p = b.premultiplied();
            c = new ColorRGBA((p >> 16 & 255) / 255f, (p >> 8 & 255) / 255f, (p & 255) / 255f, b.alpha() / 255f);
        }
        laserDot.getMaterial().setColor("Color", c);
        float dist = scene.aimDistance(cam.getLocation(), cam.getDirection());
        Vector3f flat = new Vector3f(cam.getDirection().x, 0, cam.getDirection().z).normalizeLocal();
        Vector3f hit = cam.getLocation().add(flat.mult(Math.max(0.3f, dist - 0.02f)));
        hit.y = LevelScene.WALL_HEIGHT * (0x80 + (short) hands.weaponWord(w.item(), 0x2E)) / 256f;
        Vector3f sc = cam.getScreenCoordinates(hit);
        laserDot.setLocalTranslation(cam.getWidth() / 2f - scale / 2, sc.y - scale / 2, 3);
        laserDot.setCullHint(com.jme3.scene.Spatial.CullHint.Inherit);
        if (laserMask != null) {
            laserMask.setLocalTranslation(cam.getWidth() / 2f - scale / 2, sc.y - scale / 2, 2.9f);
        }
        laserDot.setCullHint(sc.z < 1 ? com.jme3.scene.Spatial.CullHint.Inherit : com.jme3.scene.Spatial.CullHint.Always);
    }

    /** Reglage « difficulty » ($52EB6) : en « easy », la resistance du corps est doublee ($5EA2E, $50D4A). */
    private int difficultyFactor() {
        return "easy".equals(prefs.get("difficulty:")) ? 2 : 1;
    }

    /** Son commun de l'en-tete, joue sans position (a l'oreille du joueur). */
    private void playCommon(LevelMap.CommonSound s) {
        if (scene != null) {
            scene.playSound(level.map().commonSound(s), cam.getLocation());
        }
    }

    private boolean paused;
    private boolean tildeHeld;
    private boolean lookingBack;
    private fov.gs.data.ExeTexts exeTexts;

    /** Pause : tout s'arrete, texte « - pause - hit f10 to continue. » de l'executable. */
    private void setPaused(boolean p) {
        paused = p;
        if (p) {
            if (exeTexts == null) {
                try {
                    exeTexts = fov.gs.data.ExeTexts.readIfPresent(data);
                } catch (IOException e) {
                    exeTexts = null;
                }
            }
            String t = exeTexts == null ? null : exeTexts.find("pause");
            setMessage(t == null ? "- pause -" : t, infoTable());
            playCommon(LevelMap.CommonSound.PAUSE);
            flyCam.setEnabled(false);
            if (backdrop != null) {
                backdrop.show(true);
            }
        } else {
            setMessage("", -1);
            playCommon(LevelMap.CommonSound.RESUME);
            flyCam.setEnabled(true);
            if (backdrop != null) {
                backdrop.show(false);
            }
        }
    }

    private boolean helpHeld;
    private boolean shiftHeld;
    private float helpT;

    /**
     * Fiche d'aide tenue ($4F8E0) : objet en main (message 0x593 + n, n = 0x20 sans objet)
     * ou, avec Maj, creature du corps incarne (0x5B4 + corps) ; un caractere par tick, dans
     * la table de couleur de l'en-tete +0x3C.
     */
    private void updateHelp(float tpf) {
        if (!helpHeld || stage == null || messageView == null) {
            return;
        }
        helpT += tpf;
        int n;
        if (shiftHeld) {
            n = fov.gs.data.StageFile.MSG_CREATURE + Math.max(1, body);
        } else {
            int item = selected == 0 ? bodyWeapon
                    : selected <= inventory.size() ? inventory.get(selected - 1) - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT
                    : 0x20;
            n = fov.gs.data.StageFile.MSG_ITEM + item;
        }
        String text = stage.message(n);
        if (text != null) {
            messageView.setText(text, infoTable(), (int) (helpT * 50));
            messageT = 0.1f;
        }
    }

    /** Temps accumule pour le contact, applique au plus une fois par tick ($56504). */
    private float touchClock;

    /**
     * Contact des objets voisins (+0x14), dans le code du deplacement du jeu : seulement
     * quand le joueur bouge, une fois par tick au plus.
     */
    private void touch(Vector3f before, float tpf) {
        if (before.distanceSquared(cam.getLocation()) < 1e-8f || respawnT >= 0) {
            return;
        }
        touchClock += tpf;
        while (touchClock >= 1f / 50f && respawnT < 0) {
            touchClock -= 1f / 50f;
            int v = scene.touchEffectAt(cam.getLocation());
            if (v < 0) {
                playerHit(-v, "contact d'un objet");
            } else if (v > 0 && health < maxHealth) {
                health = Math.min(maxHealth, health + v);
                updateHealth();
            }
        }
    }

    /** Minuterie des scripts (action 16), en chiffres de la police du jeu. */
    private Node timerNode;
    private float timerShownAt;
    private int timerShown = -1;

    private void showTimer(int value) {
        timerShownAt = clock;
        if (hudView == null) {
            return;
        }
        if (timerNode == null) {
            timerNode = new Node("minuterie");
            guiNode.attachChild(timerNode);
        }
        int v = Math.floorMod(value, 10000);
        if (v == timerShown && !timerNode.getChildren().isEmpty()) {
            return;
        }
        timerShown = v;
        timerNode.detachAllChildren();
        float h = cam.getHeight() / 12f;
        hudView.label(timerNode, String.format(Locale.ROOT, "%04d", v), cam.getWidth() / 2f - 2.2f * h,
                cam.getHeight() - 1.4f * h, h);
    }

    /** Ecran de mort du jeu ({@link DeathScreen}) ; null en vie. */
    private DeathScreen deathScreen;
    private final FrameCapture deathCapture = new FrameCapture();

    /** Largeur de l'image de l'ecran de mort : celle de la vue du jeu. */
    private static final int DEATH_WIDTH = 320;
    /** Table de LevelNN.Alpha de l'ecran de mort ($565A8 = entree 15, $5E346). */
    private static final int DEATH_TABLE = 15;

    private void startDeathScreen(ByteBuffer shot) {
        int w = cam.getWidth();
        int h = cam.getHeight();
        int dh = Math.max(1, Math.round(DEATH_WIDTH * h / (float) w));
        fov.gs.data.IndexedImage view = DeathScreen.quantize(shot, w, h, DEATH_WIDTH, dh, level.palette());
        List<String> lines = new ArrayList<>();
        fov.gs.data.GameMenus.Page page = gameMenus == null ? null : gameMenus.page(fov.gs.data.GameMenus.TRANSMISSION_END);
        if (page != null) {
            for (fov.gs.data.GameMenus.Line l : page.lines()) {
                lines.add(l.text());
            }
        } else {
            lines.addAll(List.of("transmission", "terminated"));
        }
        fov.gs.data.HudFont font = null;
        try {
            font = fov.gs.data.HudFont.read(data);
        } catch (IOException | RuntimeException e) {
            System.err.println("Police des menus illisible : " + e.getMessage());
        }
        byte[] blur = level.alpha().copyTable(DEATH_TABLE);
        try {
            byte[] remap = fov.gs.data.ExecutableImages.deathRemap(data.resolve(fov.gs.data.GameMenus.FILE));
            if (blur != null && remap != null) {
                for (int i = 0; i < 256; i++) {
                    blur[i * 257] = remap[i];               // diagonale T[i][i] ($50AC8)
                }
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Couleurs de l'ecran de mort illisibles : " + e.getMessage());
        }
        deathScreen = new DeathScreen(view, level.palette(), level.alpha(), blur,
                level.map().menuHighlightTable(), font, lines, assetManager, w, h);
        guiNode.attachChild(deathScreen.node());
        if (weaponView != null) {
            weaponView.node().setCullHint(com.jme3.scene.Spatial.CullHint.Always);
        }
    }

    private void playerHit(int damage, String by) {
        if (respawnT >= 0) {
            return;
        }
        if (cheatGod && !by.equals("script") && !by.startsWith("contact")) {
            return;                                    // code « fullcircle »
        }
        if (godMode) {
            return;                                    // mode dieu : aucun degat
        }
        health = Math.max(0, health - damage);
        System.out.printf(Locale.ROOT, "Touche par %s : -%d, sante %d%n", by, damage, health);
        updateHealth();
        if (health == 0) {
            respawnT = Float.MAX_VALUE;                  // jusqu'a Entree ou tir sur l'ecran de mort
            healthText.setText("Vous etes mort - Entree pour continuer");
            healthText.setColor(ColorRGBA.Red);
            deathCapture.request();                      // la vue de cette image, pour l'ecran de mort
            System.out.println("Mort du joueur (" + by + ")");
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
        fov.gs.data.HandWeapons.Weapon w = heldWeapon();
        String rounds = w == null ? "" : w.unlimited() ? " (illimite)" : " (" + ammoOf(w) + " coups)";
        healthText.setText("Sante : " + health + "/" + maxHealth + "   Energie : " + energy + "   En main ["
                + (selected + 1) + "] : " + hand + rounds + "   Inventaire (" + inventory.size() + "/"
                + slotLimit() + ") : " + (inv.isEmpty() ? "vide" : inv) + "   [1-4 : choisir]");
        healthText.setColor(health > maxHealth * 3 / 10 ? ColorRGBA.Green : ColorRGBA.Orange);
        if (hudView != null) {
            List<Integer> items = new ArrayList<>();
            items.add(bodyWeapon);
            for (int t : inventory) {
                items.add(t - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT);
            }
            // au plus 4 icones sur le bord droit (inventaire sans limite apres « give all »)
            int first = Math.max(0, Math.min(selected - 1, items.size() - 4));
            List<Integer> shown = items.subList(first, Math.min(items.size(), first + 4));
            hudView.update(health, maxHealth, w == null || w.unlimited() || !ammoDisplay ? -1 : ammoOf(w), shown,
                    selected - first);
        }
    }

    /**
     * Ramassage : soin (classe 08) et energie (04) s'appliquent tout de suite, avec la
     * quantite de la fiche (provisoire : son echelle n'est pas confirmee) ; un objet
     * d'inventaire (02) prend une des 3 places (manuel : touches F1 a F3).
     */
    private boolean take(fov.gs.data.ObjectFrames.ObjectType t) {
        switch (t.itemClass()) {
            case fov.gs.data.ObjectFrames.ObjectType.HEALTH -> {
                // soin ($53970) : pris seulement si les degats subis atteignent 128, qu'il divise par deux
                int taken = maxHealth - health;
                if (taken >> 7 == 0) {
                    return false;
                }
                health = maxHealth - taken / 2;
            }
            case fov.gs.data.ObjectFrames.ObjectType.ENERGY -> {
                // gemme ($53A84) : recharge l'arme en main si sa fiche le permet (+0x1C), de +0x06
                fov.gs.data.HandWeapons.Weapon w = heldWeapon();
                if (w == null || hands.weaponWord(w.item(), 0x1C) == 0) {
                    return false;
                }
                ammo.put(w.item(), ammoOf(w) + hands.weaponWord(w.item(), 0x06));
            }
            default -> {
                int item = t.number() - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT;
                if (item >= 0 && item < 32 && (bodyItems >> item & 1) == 0) {
                    // le corps ne peut pas s'en servir ($53A0A) : le script le saura (-(n+1))
                    if (itemEvent == 0) {
                        itemEvent = -(item + 1);
                    }
                    return false;
                }
                fov.gs.data.HandWeapons.Weapon w = hands == null ? null : hands.weapon(item);
                boolean owned = item == bodyWeapon || inventory.contains(t.number());
                if (owned && w != null) {
                    // arme deja en main ou en inventaire : ses munitions (+0x16 de l'objet)
                    // s'ajoutent a sa fiche ($53A64)
                    ammo.put(item, ammoOf(w) + t.strength());
                    itemEvent = item + 1;
                    break;
                }
                if (inventory.size() >= slotLimit()) {
                    return false;
                }
                inventory.add(t.number());
                if (w != null && !ammo.containsKey(item)) {
                    ammo.put(item, t.strength() > 0 ? t.strength() : w.ammo());
                }
                if (item >= 0 && item < 32) {
                    itemEvent = item + 1;
                }
            }
        }
        System.out.printf(Locale.ROOT, "Ramasse : objet %02X (classe %02X, quantite %d)%n", t.number(),
                t.itemClass(), t.strength());
        updateHealth();
        return true;
    }

    /** Arme de l'emplacement choisi, null si ce n'est pas une arme. */
    private fov.gs.data.HandWeapons.Weapon heldWeapon() {
        if (hands == null) {
            return null;
        }
        int item = selected == 0 ? bodyWeapon
                : selected <= inventory.size() ? inventory.get(selected - 1) - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT
                : -1;
        return hands.weapon(item);
    }

    private int ammoOf(fov.gs.data.HandWeapons.Weapon w) {
        return ammo.computeIfAbsent(w.item(), k -> w.ammo());
    }

    /**
     * Tir droit devant avec l'arme en main : cadence (+0x02 de la fiche), munitions
     * (+0x04, illimitees si +0x2A), chargeur (+0x08, rechargement +0x26), degats (+0x00) ;
     * l'arme lance le projectile de sa fiche Explode (0x100 + 64 n).
     */
    /** Bouton de tir tenu : le jeu tire a nouveau des que le delai +0x02 de l'arme est ecoule. */
    private boolean fireHeld;

    private void fire() {
        if (respawnT >= 0 || outro != null || weaponView != null && !weaponView.armed()) {
            return;
        }
        fov.gs.data.HandWeapons.Weapon w = cheated(heldWeapon());
        if (w != null) {
            if (clock < nextFireT) {
                return;
            }
            if (!w.unlimited() && ammoOf(w) <= 0) {
                // arme vide ($53D40) : clic (evenement d0=4 de la fiche), chargeur remis a zero
                magazineShots.put(w.item(), 0);
                scene.weaponSound(fov.gs.data.ObjectFrames.EMPTY, w.item(), cam.getLocation());
                nextFireT = clock + w.delaySeconds();
                return;
            }
            if (w.magazine() > 0) {
                // chargeur ($53B52) : le coup qui le boucle est remplace par le rechargement,
                // son d0=6 de la fiche et delai +0x26 ($53D80)
                int n = (magazineShots.getOrDefault(w.item(), 0) + 1) % w.magazine();
                magazineShots.put(w.item(), n);
                if (n == 0) {
                    scene.weaponSound(fov.gs.data.ObjectFrames.RELOAD, w.item(), cam.getLocation());
                    nextFireT = clock + w.reload() / 50f;
                    return;
                }
            }
            if (!w.unlimited()) {
                int left = ammoOf(w);
                ammo.put(w.item(), left - 1);
                if (left - 1 == 0 && w.consumable() && selected > 0) {
                    inventory.remove(selected - 1);        // objet consomme ($53D18)
                    selected = 0;
                    equip();
                }
            }
            nextFireT = clock + w.delaySeconds();
        }
        if (weaponView != null) {
            weaponView.fire();
        }
        updateHealth();
        // le projectile part de la position du joueur, decale par la scene ($53CAC)
        Vector3f from = cam.getLocation().clone();
        from.y = cam.getLocation().y - 0.4f;
        if (w != null) {
            if (scene.launch(from, cam.getDirection(), w, null, "joueur")) {
                System.out.printf(Locale.ROOT, "Tir : projectile de l'arme %d (degats %d)%n", w.item(), w.damage());
            } else {
                // pas de projectile pour cette arme ($53BAC : fiche absente) : rien ne part
                System.out.printf(Locale.ROOT, "Tir : l'arme %d n'a pas de projectile dans ce niveau%n", w.item());
            }
            return;
        }
        LevelScene.Shot s = scene.shoot(cam.getLocation(), cam.getDirection());
        System.out.printf(Locale.ROOT, "Tir : %s a %.1f cases%s%n", s.what(), s.distance(),
                s.killed() ? ", detruit" : "");
    }

    /** Index de l'ascenseur dont la cabine contient le joueur, -1 sinon. */
    private int liftHere() {
        List<LevelMap.Start> arrivals = level.map().arrivals();
        int best = -1;
        float bestD = LIFT_RADIUS * LIFT_RADIUS;
        for (int i = 0; i < arrivals.size(); i++) {
            float dx = arrivals.get(i).x() / (float) LevelMap.CELL_UNITS - cam.getLocation().x;
            float dz = arrivals.get(i).z() / (float) LevelMap.CELL_UNITS - cam.getLocation().z;
            if (dx * dx + dz * dz <= bestD) {
                bestD = dx * dx + dz * dz;
                best = i;
            }
        }
        return best;
    }

    /** Part vers la destination choisie dans le menu de l'ascenseur. */
    private void takeLift() {
        if (liftMenu == null) {
            return;
        }
        StageFile.Destination d = liftMenu.get(liftChoice);
        if (d.levelName().equals(level.number())) {
            closeLiftMenu();                           // meme etage : on reste ($5BCE4)
            return;
        }
        if (d.isEnd()) {
            startOutro();
            return;
        }
        try {
            System.out.println("Ascenseur : niveau " + d.levelName() + ", arrivee " + d.arrival());
            enterLevel(Level.load(data, d.levelName()), d.arrival());
        } catch (IOException | RuntimeException e) {
            System.err.println("Niveau " + d.levelName() + " illisible : " + e.getMessage());
        }
    }

    /**
     * Fin de la partie : le jeu d'origine quitte et lance LevelFE.Map, qui joue
     * LevelFE.Objects ; ici la sequence passe en plein ecran, puis une nouvelle partie
     * reprend au premier niveau.
     */
    /**
     * Ouverture, dans l'ordre du script de lancement « Genetics » : GS-Foreword (prologue,
     * musique « Genetic acid3 »), Playanim GS-Anim.Cdxl (animation avec son), GS-Intro
     * (titre et credits, musique « Genetic intro »), puis le jeu. Espace ou Entree passe.
     */
    private void startIntro() {
        scene.stopAllAmbient();
        rootNode.detachChild(sceneRoot);
        if (fpp != null) {
            viewPort.removeProcessor(fpp);
            fpp = null;
        }
        for (com.jme3.scene.Spatial child : guiNode.getChildren()) {
            child.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
        }
        setDisplayFps(false);
        introStep = Integer.getInteger("gs.introfrom", 1) - 1;
        nextIntroStep();
    }

    private void nextIntroStep() {
        introStep++;
        try {
            switch (introStep) {
                case 1, 3 -> {
                    fov.gs.data.Outro pages = fov.gs.data.Outro.readIfPresent(data,
                            introStep == 1 ? "Gs-Foreword.Dat" : "Gs-Intro.Dat");
                    if (pages == null) {
                        nextIntroStep();
                        return;
                    }
                    outro = new OutroPlayer(pages, assetManager, cam.getWidth(), cam.getHeight(), this::endOutro);
                    guiNode.attachChild(outro.node());
                    System.out.println("Ouverture : " + pages.pages().size() + " pages");
                }
                case 2 -> {
                    fov.gs.data.Cdxl c = fov.gs.data.Cdxl.open(data);
                    if (c == null) {
                        nextIntroStep();
                        return;
                    }
                    System.out.println("Ouverture : animation CDXL, " + c.frameCount() + " images");
                    anim = new CdxlPlayer(c, assetManager, cam.getWidth(), cam.getHeight(), this::endAnim);
                    guiNode.attachChild(anim.node());
                }
                default -> finishIntro();
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Ouverture illisible : " + e.getMessage());
            finishIntro();
        }
    }

    private void endAnim() {
        if (anim != null) {
            guiNode.detachChild(anim.node());
            anim = null;
        }
        nextIntroStep();
    }

    private void finishIntro() {
        introStep = 0;
        for (com.jme3.scene.Spatial child : guiNode.getChildren()) {
            child.setCullHint(com.jme3.scene.Spatial.CullHint.Inherit);
        }
        setDisplayFps(shot == null);
        if (hudView != null) {
            healthText.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
        }
        level = null;                                  // pas d'etat a garder : on (re)commence
        scene = null;
        try {
            showLevel(Level.load(data, levels.get(0)));
        } catch (IOException | RuntimeException e) {
            System.err.println("Premier niveau illisible : " + e.getMessage());
        }
    }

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
        scene.stopAllAmbient();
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
        if (introStep > 0) {
            guiNode.detachChild(outro.node());
            outro = null;
            nextIntroStep();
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
        resetProgress();
        try {
            showLevel(Level.load(data, levels.get(0)));
        } catch (IOException | RuntimeException e) {
            System.err.println("Nouvelle partie impossible : " + e.getMessage());
        }
    }

    /**
     * Lance la sonde ($50B20) : la vue la suit, elle avance seule et se dirige a la souris ;
     * la touche la rappelle. Recharge entre deux sondes : en-tete +0x46 (ticks).
     */
    private void probe() {
        if (probing) {
            endProbe(null);
            return;
        }
        if (respawnT >= 0 || probeRecharge > 0) {
            return;
        }
        probing = true;
        probeT = 0;
        bodyPos.set(cam.getLocation());
        bodyRot.set(cam.getRotation());
        playCommon(LevelMap.CommonSound.PROBE_LAUNCH);
        showMessage("sonde");
        System.out.println("Sonde lancee");
    }

    private void flyProbe(float tpf) {
        probeT += tpf;
        Vector3f dir = cam.getDirection().clone();
        dir.y = 0;
        if (dir.lengthSquared() > 1e-6f) {
            dir.normalizeLocal();
        }
        Vector3f next = cam.getLocation().add(dir.mult(PROBE_SPEED * tpf));
        int cx = (int) Math.floor(next.x);
        int cz = (int) Math.floor(next.z);
        LevelScene.EnemyActor hit = scene.enemyNear(next, 0.7f);
        if (hit != null) {
            endProbe(hit);
            return;
        }
        if (scene.blocksProbe(cx, cz) || probeT >= PROBE_SECONDS) {
            System.out.printf(Locale.ROOT, "Sonde arretee en (%.1f, %.1f) apres %.2f s%n", next.x, next.z, probeT);
            endProbe(null);
            return;
        }
        cam.setLocation(next);
    }

    /**
     * Fin de vol ($50C54) : si la creature touchee est etourdie (etat 2), le joueur prend son
     * corps ; sinon elle subit les degats de la sonde (en-tete +0x42 / +0x44). La sonde coute
     * au joueur une part de sa sante ($50C8E).
     */
    private void endProbe(LevelScene.EnemyActor target) {
        probing = false;
        probeRecharge = level.map().probeRecharge() / 50f;
        cam.setLocation(bodyPos);
        cam.setRotation(bodyRot);
        if (target != null) {
            if (target.stunned()) {
                takeOver(target);
                playCommon(LevelMap.CommonSound.TAKEOVER);
                return;                                // pas de cout apres une prise ($50C80)
            }
            scene.damage(target, level.map().probeDamage(), level.map().probeEnergyDamage());
            System.out.printf(Locale.ROOT, "Sonde : ennemi %x touche, energie %d%n", target.number, target.energy);
        }
        playCommon(LevelMap.CommonSound.PROBE_RETURN);
        int cost = Math.round(64f * health / Math.max(1, maxHealth));
        health = Math.max(1, health - cost);
        updateHealth();
    }

    /**
     * Prise de corps ($50CE8) : le joueur et la creature echangent leurs fiches. Le joueur se
     * retrouve a sa place, dans son corps (resistance = force x multiplicateur du niveau,
     * dommages subis conserves, arme +0x4E, objets permis +0x32) ; son ancien corps reste
     * sur place, etourdi, et garde l'identifiant de la creature pour les scripts.
     */
    private void takeOver(LevelScene.EnemyActor e) {
        int toughness = Math.max(1, level.map().playerToughness());
        int oldType = 0x900 + (body - 1) * 0x40;
        int oldDamage = (maxHealth - health) / toughness;
        Vector3f facing = cam.getDirection().clone();
        facing.y = 0;
        facing.normalizeLocal();
        Vector3f newPos = new Vector3f(e.center.x, LevelScene.EYE_HEIGHT, e.center.z);
        fov.gs.data.ObjectFrames.EnemyType et = level.objects().enemyType(e.number);
        int carried = Math.max(0, et.strength() - e.hp) * toughness;
        scene.removeEnemy(e);
        LevelScene.EnemyActor shell = scene.addEnemy(oldType, bodyPos.x, bodyPos.z, facing.negate(), e.startCell);
        if (shell != null) {
            shell.hp = Math.max(1, shell.hp - oldDamage);
            // l'ancien corps reste etourdi (etat 2) : son energie remonte d'un point par tick
            shell.energy = -(int) (LevelScene.STUN_SECONDS * 50);
            scene.command(shell, 2);
        }
        body = (e.number - 0x900) / 0x40 + 1;
        applyBodySpeeds();
        bodyWeapon = et.word(0x4E);
        bodyItems = (long) et.word(0x32) << 16 | et.word(0x34);
        maxHealth = Math.max(1, et.strength() * toughness * difficultyFactor());
        health = Math.max(0x30, maxHealth - carried);
        cam.setLocation(newPos);
        // le jeu retourne la vue ($50D64) : on regarde vers l'ancien corps
        Vector3f back = bodyPos.subtract(newPos);
        back.y = 0;
        if (back.lengthSquared() > 1e-6f) {
            cam.lookAtDirection(back.normalizeLocal(), Vector3f.UNIT_Y);
        }
        selected = 0;
        equip();
        updateHealth();
        showMessage("transfert : nouveau corps");
        System.out.printf(Locale.ROOT, "Transfert : corps %x (n. %d), arme %d, sante %d/%d ; ancien corps %x %s en (%.1f, %.1f)%n",
                e.number, body, bodyWeapon, health, maxHealth, oldType, shell != null ? "laisse" : "absent",
                bodyPos.x, bodyPos.z);
    }

    /**
     * Briefing de l'etape (ViewerN.Pictures), montre comme le jeu en arrivant dans une
     * nouvelle etape ($5EF5C) ; touche pour passer a la page suivante.
     */
    private void startBriefing(char stageDigit) {
        try {
            fov.gs.data.PictureViewer v = fov.gs.data.PictureViewer.forStage(data, stageDigit);
            if (v == null) {
                return;
            }
            List<fov.gs.data.PictureViewer.Page> pages = v.pages(fov.gs.data.PictureViewer.languageIndex(language));
            if (pages.isEmpty()) {
                pages = v.pages(fov.gs.data.PictureViewer.languageIndex("English"));
            }
            if (briefing != null) {
                guiNode.detachChild(briefing.node());
            }
            briefing = new BriefingPlayer(pages, assetManager, cam.getWidth(), cam.getHeight(), this::endBriefing);
            if (briefing.isEmpty()) {
                briefing = null;
                return;
            }
            guiNode.attachChild(briefing.node());
            System.out.println("Briefing de l'etape " + stageDigit + " : " + pages.size() + " pages");
        } catch (IOException | RuntimeException e) {
            System.err.println("Briefing illisible : " + e.getMessage());
        }
    }

    private void endBriefing() {
        if (briefing != null) {
            guiNode.detachChild(briefing.node());
            briefing = null;
        }
    }

    /** Garde l'etat du niveau courant (portes, objets detruits ou ramasses, murs, script). */
    private void rememberLevel() {
        if (scene == null || level == null || outro != null) {
            return;
        }
        if (mapOverlay != null) {
            knownCells.put(level.number(), mapOverlay.known());
        }
        memory.put(level.number(), new GameSave.LevelMemory(scene.snapshot(),
                levelScript == null ? null : levelScript.state()));
        if (stageScript != null) {
            stageMemory.put(level.number().substring(0, 1), stageScript.state());
        }
    }

    /** Sauvegarde la partie (point de controle d'un script, ou F5). */
    private void saveGame(String why) {
        checkpointSaved = true;
        rememberLevel();
        GameSave g = new GameSave();
        g.level = level.number();
        g.x = cam.getLocation().x;
        g.z = cam.getLocation().z;
        float[] angles = cam.getRotation().toAngles(null);
        g.yaw = angles[1];
        g.health = health;
        g.energy = energy;
        g.body = body;
        g.bodyWeapon = bodyWeapon;
        g.bodyItems = bodyItems;
        g.selected = selected;
        g.inventory.addAll(inventory);
        g.ammo.putAll(ammo);
        g.vars = scriptVars.clone();
        g.longVar = scriptLong[0];
        g.levels.putAll(memory);
        g.stages.putAll(stageMemory);
        try {
            g.write(GameSave.defaultFile());
            System.out.println("Partie sauvegardee (" + why + ") : " + GameSave.defaultFile());
            showMessage("partie sauvegardee");
        } catch (IOException e) {
            System.err.println("Sauvegarde impossible : " + e.getMessage());
        }
    }

    /** Reprend la partie sauvegardee (F9, ou -Dgs.load=true au depart). */
    private void loadGame() {
        java.nio.file.Path file = GameSave.defaultFile();
        if (!Files.exists(file)) {
            System.out.println("Aucune partie sauvegardee : " + file);
            return;
        }
        try {
            GameSave g = GameSave.read(file);
            Level lvl = Level.load(data, g.level);
            memory.clear();
            memory.putAll(g.levels);
            stageMemory.clear();
            stageMemory.putAll(g.stages);
            inventory.clear();
            inventory.addAll(g.inventory);
            ammo.clear();
            ammo.putAll(g.ammo);
            System.arraycopy(g.vars, 0, scriptVars, 0, scriptVars.length);
            scriptLong[0] = g.longVar;
            body = g.body;
            applyBodySpeeds();
            bodyWeapon = g.bodyWeapon;
            bodyItems = g.bodyItems;
            selected = Math.min(g.selected, inventory.size());
            energy = g.energy;
            if (scene != null) {
                scene.stopAllAmbient();
            }
            level = null;                              // ne pas ecraser l'etat charge
            scene = null;
            showLevel(lvl);
            levelEntered = false;
            cam.setLocation(new Vector3f(g.x, LevelScene.EYE_HEIGHT, g.z));
            cam.setRotation(new Quaternion().fromAngles(0, g.yaw, 0));
            health = Math.max(1, Math.min(g.health, maxHealth));
            updateHealth();
            System.out.println("Partie reprise : niveau " + g.level);
            showMessage("partie reprise");
        } catch (IOException | RuntimeException e) {
            System.err.println("Reprise impossible : " + e.getMessage());
        }
    }

    /** Objet d'inventaire 30 : capsule bioshifter, qui sauvegarde la partie quand on la choisit. */
    private static final int BIOSHIFTER_POD = 30;

    /** Message n du fichier d'etape (dans la langue choisie). */
    private void showStageMessage(int n) {
        String text = stage == null ? null : stage.message(n);
        if (text != null && !text.isEmpty()) {
            setMessage(text, infoTable());
            messageT = 4f;
            messageShownAt = clock;
            System.out.println("Message " + n + " : " + text.replace('\n', ' '));
        }
    }

    private void showMessage(String text) {
        setMessage(text, infoTable());
        messageT = 3f;
    }

    /** Scripts du niveau et de l'etape (fichier StageNN), relus a chaque entree dans le niveau. */
    private void loadScripts(Level lvl) {
        levelScript = null;
        stageScript = null;
        if (stage == null) {
            return;
        }
        int bcd = Integer.parseInt(lvl.number(), 16);
        byte[] l = stage.levelScript(bcd);
        byte[] g = stage.stageScript();
        levelScript = l == null ? null : new fov.gs.data.LevelScript(l, scriptVars, scriptLong);
        stageScript = g == null ? null : new fov.gs.data.LevelScript(g, scriptVars, scriptLong);
        levelEntered = true;
        setMessage("", -1);
        reportedActions.clear();
    }

    /** Une image de script, comme le jeu ($4F6FE) : script du niveau, puis celui de l'etape. */
    private void runScripts(float tpf) {
        touchedLocked = scene.takeTouchedLockedDoors();
        openedDoors = scene.takeOpenedDoors();
        switchUsed = scene.takeSwitchUsed();
        scriptTicks += tpf * 50f;
        carriedKey = -1;
        ScriptWorld w = new ScriptWorld((int) scriptTicks);
        scriptTicks -= (int) scriptTicks;
        if (levelScript != null) {
            levelScript.run(w);
        }
        if (stageScript != null) {
            stageScript.run(w);
        }
        if (levelEntered) {
            System.out.println("Scripts : " + scene.lockedDoorCount() + " portes verrouillees a l'entree");
        }
        levelEntered = false;
        itemEvent = 0;
        itemSwitched = false;
        if (messageT > 0) {
            messageT -= tpf;
            if (messageT <= 0) {
                setMessage("", -1);
            }
        }
    }

    /** Le monde vu par les scripts. */
    private final class ScriptWorld implements fov.gs.data.LevelScript.World {
        private final int ticks;

        ScriptWorld(int ticks) {
            this.ticks = ticks;
        }

        @Override
        public int wallStrip(int cell) {
            return scene.wallStripAt(cell);
        }

        @Override
        public void setWallStrip(int cell, int strip) {
            scene.setWallStrip(cell, strip);
        }

        @Override
        public int itemInHand() {
            if (selected == 0) {
                return bodyWeapon < 0 ? 0x20 : bodyWeapon;
            }
            return selected <= inventory.size()
                    ? inventory.get(selected - 1) - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT : 0x20;
        }

        @Override
        public boolean carries(int item) {
            // cartes d'acces et autres objets sans fiche d'arme : l'inventaire suffit
            if (item < 0 || item >= 32 || hands != null && hands.weapon(item) != null) {
                return false;
            }
            boolean has = item == bodyWeapon || inventory.contains(item + fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT);
            if (has && itemInHand() != item) {
                carriedKey = item;                         // retire par l'action 31 a la place de l'objet en main
            }
            return has;
        }

        @Override
        public Boolean objectIntact(int cell) {
            LevelScene.Target t = scene.targetAt(cell);
            return t == null ? null : t.alive();
        }

        @Override
        public boolean touchedLockedDoor(int cell) {
            return touchedLocked.contains(cell);
        }

        @Override
        public boolean openedDoor(int cell) {
            return openedDoors.contains(cell);
        }

        @Override
        public boolean switchingItem() {
            return itemSwitched;
        }

        @Override
        public int body() {
            return body;
        }

        @Override
        public int playerCell() {
            Vector3f p = cam.getLocation();
            return (int) Math.floor(p.z) * LevelMap.WIDTH + (int) Math.floor(p.x);
        }

        @Override
        public int playerAngle() {
            Vector3f d = cam.getDirection();
            double a = Math.atan2(d.z, d.x) * LevelMap.FULL_TURN / (2 * Math.PI);
            return (int) Math.floorMod(Math.round(a), (long) LevelMap.FULL_TURN);
        }

        @Override
        public boolean levelEntered() {
            return levelEntered;
        }

        @Override
        public boolean switchUsed() {
            return switchUsed;
        }

        @Override
        public int itemEvent() {
            return itemEvent;
        }

        @Override
        public fov.gs.data.LevelScript.Door door(int cell) {
            LevelScene.Door d = scene.doorAt(cell);
            if (d == null) {
                return null;
            }
            return new fov.gs.data.LevelScript.Door() {
                @Override
                public boolean locked() {
                    return d.locked;
                }

                @Override
                public void setLocked(boolean locked) {
                    d.locked = locked;
                }

                @Override
                public boolean destroyed() {
                    return false;
                }

                @Override
                public boolean open() {
                    return d.state() != LevelScene.Door.State.CLOSED;
                }

                @Override
                public void startOpening() {
                    if (d.open()) {
                        scene.playDoorSound(d, true);
                    }
                }

                @Override
                public void startClosing() {
                    if (d.close()) {
                        scene.playDoorSound(d, false);
                    }
                }
            };
        }

        @Override
        public int enemiesAlive() {
            return scene.enemiesAlive();
        }

        @Override
        public boolean enemyAlive(int id) {
            return scene.enemyAlive(id);
        }

        @Override
        public boolean continueHeld() {
            // essais : -Dgs.enter=true tient Entree une image sur deux (briefings passes)
            if (Boolean.getBoolean("gs.enter")) {
                return (frames & 1) == 0;
            }
            return enterHeld;
        }

        @Override
        public void message(int number, int table) {
            String text = stage == null ? null : stage.message(number);
            if (text == null || text.isEmpty()) {
                return;
            }
            // un message redemande a chaque image (boucle « tant que » d'un briefing) ne
            // recouvre pas un message ponctuel affiche depuis moins de MESSAGE_HOLD secondes
            boolean continuous = clock - lastRequest.getOrDefault(number, -1f) < 0.25f;
            lastRequest.put(number, clock);
            if (!continuous && messageT > 0 && text.equals(messageText.getText())) {
                return;                                    // deja affiche (porte heurtee a nouveau) : pas de repetition
            }
            if (!text.equals(messageText.getText())) {
                if (continuous && clock - messageShownAt < MESSAGE_HOLD) {
                    return;
                }
                System.out.println("Message " + number + " : " + text.replace('\n', ' '));
                messageShownAt = clock;
            }
            setMessage(text, table);
            messageT = 6f;
        }

        @Override
        public void damagePlayer(int amount) {
            // action 13 ($51C00) : degats subis -= b x ticks ; b est negatif dans les scripts
            // (-1 a -5000 : -b par tick), un debordement donne 0x7FFF, la mort
            int d = -amount * ticks;
            if (d > 0) {
                playerHit(Math.min(d, 0x7FFF), "script");
            } else if (d < 0) {
                health = Math.min(maxHealth, health - d);
                updateHealth();
            }
        }

        @Override
        public void destroyObject(int cell) {
            scene.destroyAt(cell);
        }

        @Override
        public void commandEnemy(int id, int order) {
            scene.commandEnemy(id, order);
        }

        @Override
        public void commandBody(int body, int order) {
            scene.commandBody(body, order);
        }

        @Override
        public void startAmbient(int cell, int sound) {
            scene.startAmbient(cell, sound);
        }

        @Override
        public void stopAmbient(int cell) {
            scene.stopAmbient(cell);
        }

        @Override
        public void triggerObject(int cell) {
            scene.animateObject(cell, true);
        }

        @Override
        public void animateObject(int cell, boolean run) {
            scene.animateObject(cell, run);
        }

        @Override
        public int shadeStart() {
            return shadeStart;
        }

        @Override
        public void setShadeStart(int d0) {
            if (d0 == shadeStart) {
                return;
            }
            shadeStart = d0;
            if (shadeFilter != null) {
                shadeFilter.setLevels(level.map().shadeLevels(d0));
            }
        }

        @Override
        public int ticks() {
            return ticks;
        }

        @Override
        public void playSound(int sound) {
            scene.playSound(sound, cam.getLocation());
        }

        @Override
        public void cdTrack(int track) {
            if (reportedActions.add(1000 + track)) {
                System.out.println("Script : piste " + track + " du CD audio (musique absente de la publication)");
            }
        }

        @Override
        public void checkpoint() {
            saveGame("point de controle");
        }

        @Override
        public void setShadeTable(int entry) {
            if (shadeFilter != null && shadeFilter.setTable(entry)) {
                System.out.println("Script : table d'ombrage " + entry + " de LevelNN.Alpha");
            }
        }

        @Override
        public void setTouchEffect(int cell, int value) {
            scene.setTouchEffect(cell, value);
        }

        @Override
        public void showTimer(int value, int colour) {
            Main.this.showTimer(value);
        }

        @Override
        public void removeHeldItem() {
            int key = carriedKey;
            carriedKey = -1;
            if (key >= 0 && itemInHand() != key
                    && inventory.remove(Integer.valueOf(key + fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT))) {
                if (selected > inventory.size()) {
                    selected = 0;
                }
                equip();
                updateHealth();
                return;
            }
            if (selected > 0 && selected <= inventory.size()) {
                inventory.remove(selected - 1);
                selected = 0;
                equip();
                updateHealth();
            }
        }

        @Override
        public void stopPlayer() {
            // pas d'elan dans notre deplacement : rien a annuler
        }

        @Override
        public void unsupported(int code, int a, int b) {
            if (reportedActions.add(code)) {
                System.out.printf(Locale.ROOT, "Script : action %d (%d, %d) non reproduite%n", code, a, b);
            }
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
        if (slot > 0 && inventory.get(slot - 1) - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT == BIOSHIFTER_POD) {
            // capsule bioshifter : « select to save your position » (messages 97 a 99)
            inventory.remove(slot - 1);
            showStageMessage(98);
            saveGame("capsule bioshifter");
            showStageMessage(99);
            selected = 0;
            equip();
            updateHealth();
            return;
        }
        LevelScene.Pickup under = slot > 0 ? scene.itemUnder(cam.getLocation()) : null;
        if (under != null && inventory.size() >= slotLimit() && slot <= inventory.size()) {
            // echange ($4FCD4) : F2 / F3 au-dessus d'un objet le prend a la place de celui
            // de l'emplacement, qui est pose au sol
            int item = under.type.number() - fov.gs.data.HandWeapons.FIRST_ITEM_OBJECT;
            if (item >= 0 && item < 32 && (bodyItems >> item & 1) != 0) {
                int old = inventory.set(slot - 1, under.type.number());
                scene.takeItem(under);
                scene.dropItem(old, cam.getLocation());
                fov.gs.data.HandWeapons.Weapon w = hands == null ? null : hands.weapon(item);
                if (w != null && !ammo.containsKey(item)) {
                    ammo.put(item, under.type.strength() > 0 ? under.type.strength() : w.ammo());
                }
                itemEvent = item + 1;
                System.out.printf(Locale.ROOT, "Echange : objet %02X pose, objet %02X pris%n", old, under.type.number());
                selected = -1;                             // force le son du choix
            }
        }
        if (slot != selected) {
            fov.gs.data.HandWeapons.Weapon before = selected < 0 ? null : heldWeapon();
            selected = slot;
            itemSwitched = true;
            fov.gs.data.HandWeapons.Weapon w = heldWeapon();
            if (w != null && (before == null || before.item() != w.item())) {
                scene.weaponSound(fov.gs.data.ObjectFrames.SELECT, w.item(), cam.getLocation());   // $4FD26
            }
        }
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
            if ((weaponView == null || child != weaponView.node()) && child != messageText
                    && (messageView == null || child != messageView.node())
                    && (backdrop == null || child != backdrop.node())
                    && (menu == null || child != menu.node()) && child != liftTitles
                    && (mapOverlay == null || child != mapOverlay.node())
                    && (hudView == null || child != hudView.node())
                    && (briefing == null || child != briefing.node())
                    && (outro == null || child != outro.node())
                    && (anim == null || child != anim.node())
                    && (liftScreen == null || child != liftScreen.node())
                    && (deathScreen == null || child != deathScreen.node())) {
                child.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
            }
        }
    }

    private void closeLiftMenu() {
        if (liftMenu != null) {
            flyCam.setEnabled(true);
            inputManager.setCursorVisible(false);
        }
        liftMenu = null;
        liftMenuLift = -1;
        if (liftScreen != null) {
            liftScreen.hide();
        }
        if (backdrop != null) {
            backdrop.show(false);
        }
        if (liftText != null) {
            liftText.setText("");
        }
        liftTitles.detachAllChildren();
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (physics != null && movement != null && !probing) {
            movement.afterPhysics();                   // la simulation a tourne avant cette image
            physics.stop();                            // le pas de cette image est fixe plus loin
            physics.sync();
        }
        // souris : recapturee des qu'aucun ecran ne la libere (perte du focus de la fenetre...)
        boolean freeCursor = paused || liftMenu != null || menu != null && menu.isOpen();
        if (!freeCursor && inputManager.isCursorVisible() && !Boolean.getBoolean("gs.fly")) {
            flyCam.setEnabled(true);
            inputManager.setCursorVisible(false);
        }
        if (backdrop != null) {
            backdrop.update(tpf);
        }
        if (paused) {
            countShot();
            return;
        }
        if (menu != null && menu.isOpen()) {
            menu.update(tpf);
            if (liftScreen != null) {
                liftScreen.update(tpf);
            }
            if (menuCloseT > 0) {
                menuCloseT -= tpf;
                if (menuCloseT <= 0) {
                    menu.close();
                }
            }
            countShot();
            return;
        }
        if (liftMenu != null) {
            // ecran d'ascenseur : boucle fermee dans le jeu ($5BC2A), ni monde ni scripts
            liftScreen.update(tpf);
            countShot();
            return;
        }
        if (briefing != null) {
            briefing.update(tpf);
            countShot();
            return;
        }
        if (anim != null) {
            anim.update(tpf);
            countShot();
            return;
        }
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
        updateHelp(tpf);
        if (frames == Integer.getInteger("gs.mort", -1) && respawnT < 0) {
            playerHit(0x7FFF, "essai");                  // essais : -Dgs.mort=n tue le joueur a l'image n
        }
        updateLaser();
        if (!movement.isFlying()) {
            Vector3f c = cam.getLocation();
            // la sonde : +0x58 = 0x80, +0x40 = 0x50 ($50B68)
            float y = probing ? eyeOf(0x80 + bob.eyeRise(0x50)) : eyeOf(eyeBase + bob.eyeRise(bobAmplitude));
            if (Math.abs(c.y - y) > 1e-4f) {
                cam.setLocation(new Vector3f(c.x, y, c.z));
            }
        }
        if (mapOverlay != null && !probing) {
            mapOverlay.update(cam.getLocation(), cam.getDirection(), tpf);
        }
        if (respawnT >= 0) {
            ByteBuffer shot = deathCapture.take();
            if (shot != null && deathScreen == null) {
                startDeathScreen(shot);
            }
            if (deathScreen != null) {
                deathScreen.update(tpf);
                if ((enterHeld || fireHeld) && deathScreen.shown() > 1f) {
                    respawnT = 0;                        // le jeu attend une touche ($50712)
                }
            } else if (respawnT > 1e6f && deathCapture.failed()) {
                respawnT = 2f;
            }
            respawnT -= tpf;
            if (respawnT < 0) {
                if (checkpointSaved && Files.exists(GameSave.defaultFile())) {
                    // manuel : on repart de la derniere position enregistree par un BioShifter
                    loadGame();
                    return;
                }
                try {
                    fullHealth = true;
                    showLevel(Level.load(data, level.number()));
                } catch (IOException e) {
                    System.err.println("Redemarrage impossible : " + e.getMessage());
                }
            }
            countShot();
            return;
        }
        if (firesLeft > 0 && clock >= nextFireT) {
            firesLeft--;
            fire();
        }
        if (probeRecharge > 0) {
            probeRecharge -= tpf;
        } else if (probesLeft > 0 && !probing) {
            probesLeft--;
            probe();
        }
        if (probing) {
            flyProbe(Math.min(tpf, 1f / 30f));
            scene.update(bodyPos, tpf);
        } else {
            Vector3f before = cam.getLocation().clone();
            movement.update(tpf);
            touch(before, tpf);
            scene.update(cam.getLocation(), tpf);
            if (timerNode != null && clock - timerShownAt > 0.25f) {
                timerNode.detachAllChildren();            // le script a cesse d'afficher la minuterie
            }
        }
        if (fireHeld && clock >= nextFireT && heldWeapon() != null) {
            fire();                                        // tir continu tant que le bouton est tenu
        }
        bob.update(tpf, movement != null && movement.hasMoveInput());
        if (weaponView != null) {
            weaponView.setBob(bob.state(), bob.weaponPhase());
            weaponView.update(tpf);
        }
        runScripts(tpf);
        clock += tpf;
        if (FPS_LOG) {
            fpsFrames++;
            fpsT += tpf;
            if (fpsT >= 1f) {
                System.out.printf(Locale.ROOT, "Images/s : %.0f (pire image %.1f ms)%n", fpsFrames / fpsT, fpsWorst * 1000);
                fpsFrames = 0;
                fpsT = 0;
                fpsWorst = 0;
            }
            fpsWorst = Math.max(fpsWorst, tpf);
        }
        if (reportT > 0) {
            reportT -= Math.min(tpf, 1f / 30f);
            if (reportT <= 0) {
                System.out.println("Rapport : " + scene.movedReport());
            }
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
