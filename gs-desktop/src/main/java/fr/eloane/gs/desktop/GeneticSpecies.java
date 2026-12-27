package fr.eloane.gs.desktop;

import fr.eloane.gs.data.Level;
import fr.eloane.gs.engine.audio.AudioRenderer;
import fr.eloane.gs.engine.input.InputManager;
import fr.eloane.gs.engine.input.KeyInput;
import fr.eloane.gs.engine.input.MouseInput;
import fr.eloane.gs.game.GameSave;
import fr.eloane.gs.game.Main;
import fr.eloane.kit.audio.Mixer;
import fr.eloane.kit.audio.Speaker;
import fr.eloane.kit.audio.desktop.DesktopAudio;
import fr.eloane.kit.data.DataDirs;
import fr.eloane.kit.data.DiskSet;
import fr.eloane.kit.data.PortConfig;
import fr.eloane.kit.display.Geometry;
import fr.eloane.kit.display.Mouse;
import fr.eloane.kit.display.desktop.KitWindow;
import fr.eloane.kit.launcher.PortLauncher;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Genetic Species sur PC : lanceur du kit (fichiers du jeu), fenetre OpenGL calee sur 50 Hz,
 * clavier et souris traduits pour le jeu, son par OpenAL (ou Java Sound).
 *
 * <p>{@code GeneticSpecies [niveau [dossier]]} : sans niveau, l'ouverture du jeu est jouee.
 */
public final class GeneticSpecies {

    /** Donnees du jeu a cote du projet (developpement). */
    private static final Path DEV_DATA = Path.of("..", "sources", "Genetics");

    private GeneticSpecies() {
    }

    public static void main(String[] args) throws IOException {
        String number = args.length > 0 ? String.format(Locale.ROOT, "%02d", Integer.parseInt(args[0])) : "01";
        Path data = args.length > 1 ? Path.of(args[1]) : findData();
        if (data == null) {
            return;                                        // le joueur a quitte le lanceur
        }
        System.out.println("Donnees du jeu : " + data);
        Level level = Level.load(data, number);
        String shot = System.getProperty("gs.shot");
        Main game = new Main(data, Main.availableLevels(data), level, shot == null ? null : Path.of(shot),
                args.length == 0);

        Mixer mixer = new Mixer();
        AudioRenderer audio = new AudioRenderer(mixer.rate());
        AudioRenderer.setCurrent(audio);
        mixer.add(audio);
        Speaker speaker = DesktopAudio.start(mixer);

        KitWindow window = KitWindow.open("Genetic Species", "geneticspecies",
                new Geometry(Main.WIDTH, Main.HEIGHT, 2));
        // le clavier va au jeu par ses propres actions (touches redefinissables) : le pad ne
        // garde que les manettes
        for (int key : new int[] {GLFW_LEFT, GLFW_RIGHT, GLFW_UP, GLFW_DOWN, GLFW_LEFT_CONTROL, GLFW_RIGHT_CONTROL}) {
            window.unbind(key);
        }
        InputManager input = game.getInputManager();
        window.onKey(new KitWindow.KeyListener() {
            @Override
            public void key(int key, int scancode, boolean pressed, int mods) {
                Integer code = KEYS.get(key);
                if (code != null) {
                    input.keyEvent(code, pressed ? typed(key, scancode) : '\0', pressed);
                }
            }
        });
        Mouse mouse = window.mouse();
        game.setInputSource(new fr.eloane.gs.engine.app.PadKeys() {
            private int buttons;
            private double restX;
            private double restY;
            private final Map<Integer, List<String>> script = keyScript(System.getProperty("gs.keys"));
            private int steps;

            @Override
            public void poll(InputManager in, fr.eloane.kit.display.Pad pad) {
                super.poll(in, pad);
                // essais : -Dgs.keys=60:RETURN,100:UP+,160:UP- (pas du jeu : touche frappee, enfoncee, relachee)
                for (String k : script.getOrDefault(++steps, List.of())) {
                    boolean down = !k.endsWith("-");
                    String name = k.replaceAll("[+-]$", "");
                    try {
                        int code = KeyInput.class.getField("KEY_" + name).getInt(null);
                        in.keyEvent(code, name.length() == 1 ? Character.toLowerCase(name.charAt(0))
                                : name.equals("RETURN") ? '\r' : '\0', down);
                        if (!k.endsWith("+") && !k.endsWith("-")) {
                            in.keyEvent(code, '\0', false);
                        }
                    } catch (ReflectiveOperationException e) {
                        System.err.println("Touche inconnue : " + name);
                    }
                }
                // deplacement fractionnaire garde d'un pas a l'autre : un mouvement lent n'est
                // pas perdu dans l'arrondi
                double[] d = mouse.takeMotion();
                restX += d[0];
                restY -= d[1];
                int dx = (int) restX;
                int dy = (int) restY;
                restX -= dx;
                restY -= dy;
                double wheel = mouse.takeWheel();
                in.mouseMotionEvent(dx, dy, (int) Math.signum(wheel));
                int now = mouse.buttons();
                for (int b = 0; b < 3; b++) {
                    boolean was = (buttons >> b & 1) != 0;
                    boolean is = (now >> b & 1) != 0;
                    if (was != is) {
                        in.mouseButtonEvent(b == Mouse.LEFT ? MouseInput.BUTTON_LEFT
                                : b == Mouse.RIGHT ? MouseInput.BUTTON_RIGHT : MouseInput.BUTTON_MIDDLE, is);
                    }
                }
                buttons = now;
            }
        });
        // pointeur cache par le jeu : souris capturee (au prochain clic dans la fenetre)
        input.onCursorChange(() -> window.grabMouse(!input.isCursorVisible()));
        window.grabMouse(!input.isCursorVisible());
        game.onStop(window::close);
        try {
            window.run(game);
        } finally {
            speaker.close();
        }
        System.exit(0);
    }

    /**
     * Lanceur commun (amiga-port-kit) : logo du studio, recherche des fichiers du jeu, sinon
     * import des archives Aminet, d'un dossier deja installe, ou telechargement. Les
     * installations faites par les versions precedentes du moteur sont reprises telles quelles.
     */
    private static Path findData() {
        PortConfig config;
        try {
            config = PortConfig.locate(GeneticSpecies.class.getClassLoader());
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

    private static Map<Integer, List<String>> keyScript(String spec) {
        Map<Integer, List<String>> out = new HashMap<>();
        if (spec != null) {
            for (String part : spec.split(",")) {
                String[] p = part.trim().split(":");
                out.computeIfAbsent(Integer.parseInt(p[0]), k -> new ArrayList<>()).add(p[1].toUpperCase(Locale.ROOT));
            }
        }
        return out;
    }

    /** Caractere tape (menus : noms, mots de passe), en minuscules, selon la disposition du clavier. */
    private static char typed(int key, int scancode) {
        if (key >= 'A' && key <= 'Z') {
            char c = KitWindow.letter(key, scancode);
            return Character.toLowerCase(c == 0 ? (char) key : c);
        }
        if (key >= 32 && key < 127) {
            return (char) key;
        }
        if (key >= GLFW_KP_0 && key <= GLFW_KP_0 + 9) {
            return (char) ('0' + key - GLFW_KP_0);
        }
        return switch (key) {
            case GLFW_ENTER, GLFW_KP_ENTER -> '\r';
            case GLFW_BACKSPACE -> '\b';
            case GLFW_TAB -> '\t';
            default -> '\0';
        };
    }

    // ------------------------------------------------------------------ GLFW -> codes du jeu

    private static final int GLFW_RIGHT = 262;
    private static final int GLFW_LEFT = 263;
    private static final int GLFW_DOWN = 264;
    private static final int GLFW_UP = 265;
    private static final int GLFW_ENTER = 257;
    private static final int GLFW_TAB = 258;
    private static final int GLFW_BACKSPACE = 259;
    private static final int GLFW_KP_0 = 320;
    private static final int GLFW_KP_ENTER = 335;
    private static final int GLFW_LEFT_CONTROL = 341;
    private static final int GLFW_RIGHT_CONTROL = 345;

    private static final Map<Integer, Integer> KEYS = new HashMap<>();

    static {
        int[] letters = {KeyInput.KEY_A, KeyInput.KEY_B, KeyInput.KEY_C, KeyInput.KEY_D, KeyInput.KEY_E,
            KeyInput.KEY_F, KeyInput.KEY_G, KeyInput.KEY_H, KeyInput.KEY_I, KeyInput.KEY_J, KeyInput.KEY_K,
            KeyInput.KEY_L, KeyInput.KEY_M, KeyInput.KEY_N, KeyInput.KEY_O, KeyInput.KEY_P, KeyInput.KEY_Q,
            KeyInput.KEY_R, KeyInput.KEY_S, KeyInput.KEY_T, KeyInput.KEY_U, KeyInput.KEY_V, KeyInput.KEY_W,
            KeyInput.KEY_X, KeyInput.KEY_Y, KeyInput.KEY_Z};
        for (int i = 0; i < 26; i++) {
            KEYS.put('A' + i, letters[i]);
        }
        int[] digits = {KeyInput.KEY_0, KeyInput.KEY_1, KeyInput.KEY_2, KeyInput.KEY_3, KeyInput.KEY_4,
            KeyInput.KEY_5, KeyInput.KEY_6, KeyInput.KEY_7, KeyInput.KEY_8, KeyInput.KEY_9};
        int[] pad = {KeyInput.KEY_NUMPAD0, KeyInput.KEY_NUMPAD1, KeyInput.KEY_NUMPAD2, KeyInput.KEY_NUMPAD3,
            KeyInput.KEY_NUMPAD4, KeyInput.KEY_NUMPAD5, KeyInput.KEY_NUMPAD6, KeyInput.KEY_NUMPAD7,
            KeyInput.KEY_NUMPAD8, KeyInput.KEY_NUMPAD9};
        for (int i = 0; i < 10; i++) {
            KEYS.put('0' + i, digits[i]);
            KEYS.put(GLFW_KP_0 + i, pad[i]);
        }
        int[] f = {KeyInput.KEY_F1, KeyInput.KEY_F2, KeyInput.KEY_F3, KeyInput.KEY_F4, KeyInput.KEY_F5,
            KeyInput.KEY_F6, KeyInput.KEY_F7, KeyInput.KEY_F8, KeyInput.KEY_F9};
        for (int i = 0; i < f.length; i++) {
            KEYS.put(290 + i, f[i]);                       // F10, F11, F12 : au kit
        }
        KEYS.put(32, KeyInput.KEY_SPACE);
        KEYS.put(39, KeyInput.KEY_APOSTROPHE);
        KEYS.put(44, KeyInput.KEY_COMMA);
        KEYS.put(45, KeyInput.KEY_MINUS);
        KEYS.put(46, KeyInput.KEY_PERIOD);
        KEYS.put(47, KeyInput.KEY_SLASH);
        KEYS.put(59, KeyInput.KEY_SEMICOLON);
        KEYS.put(61, KeyInput.KEY_EQUALS);
        KEYS.put(91, KeyInput.KEY_LBRACKET);
        KEYS.put(92, KeyInput.KEY_BACKSLASH);
        KEYS.put(93, KeyInput.KEY_RBRACKET);
        KEYS.put(96, KeyInput.KEY_GRAVE);
        KEYS.put(161, KeyInput.KEY_BACKSLASH);             // touche < > des claviers europeens
        KEYS.put(256, KeyInput.KEY_ESCAPE);
        KEYS.put(GLFW_ENTER, KeyInput.KEY_RETURN);
        KEYS.put(GLFW_TAB, KeyInput.KEY_TAB);
        KEYS.put(GLFW_BACKSPACE, KeyInput.KEY_BACK);
        KEYS.put(260, KeyInput.KEY_INSERT);
        KEYS.put(261, KeyInput.KEY_DELETE);
        KEYS.put(GLFW_RIGHT, KeyInput.KEY_RIGHT);
        KEYS.put(GLFW_LEFT, KeyInput.KEY_LEFT);
        KEYS.put(GLFW_DOWN, KeyInput.KEY_DOWN);
        KEYS.put(GLFW_UP, KeyInput.KEY_UP);
        KEYS.put(266, KeyInput.KEY_PGUP);
        KEYS.put(267, KeyInput.KEY_PGDN);
        KEYS.put(268, KeyInput.KEY_HOME);
        KEYS.put(269, KeyInput.KEY_END);
        KEYS.put(280, KeyInput.KEY_CAPITAL);
        KEYS.put(281, KeyInput.KEY_SCROLL);
        KEYS.put(282, KeyInput.KEY_NUMLOCK);
        KEYS.put(284, KeyInput.KEY_PAUSE);
        KEYS.put(330, KeyInput.KEY_DECIMAL);
        KEYS.put(331, KeyInput.KEY_DIVIDE);
        KEYS.put(332, KeyInput.KEY_MULTIPLY);
        KEYS.put(333, KeyInput.KEY_SUBTRACT);
        KEYS.put(334, KeyInput.KEY_ADD);
        KEYS.put(GLFW_KP_ENTER, KeyInput.KEY_NUMPADENTER);
        KEYS.put(340, KeyInput.KEY_LSHIFT);
        KEYS.put(GLFW_LEFT_CONTROL, KeyInput.KEY_LCONTROL);
        KEYS.put(342, KeyInput.KEY_LMENU);
        KEYS.put(343, KeyInput.KEY_LMETA);
        KEYS.put(344, KeyInput.KEY_RSHIFT);
        KEYS.put(GLFW_RIGHT_CONTROL, KeyInput.KEY_RCONTROL);
        KEYS.put(346, KeyInput.KEY_RMENU);
        KEYS.put(347, KeyInput.KEY_RMETA);
    }
}
