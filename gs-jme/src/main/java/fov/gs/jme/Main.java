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
import com.jme3.system.AppSettings;
import com.jme3.util.BufferUtils;
import fov.gs.data.Level;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL11;

/**
 * Visite libre d'un niveau Genetic Species, decode a la volee depuis les fichiers
 * d'origine du joueur. Aucune donnee du jeu n'est embarquee.
 *
 * <pre>
 * arguments : [niveau, ex. 01] [dossier GeneticSpecies]
 * -Dgs.shot=fichier.png : capture d'ecran apres quelques images, puis sortie
 * -Dgs.cam=x,y,z        : position de la camera (x = colonne, z = rangee, y = hauteur)
 * -Dgs.yaw=degres       : cap ; 0 = vers +Z (rangees croissantes), 90 = vers +X,
 *                         -90 = vers -X, 180 = vers -Z (camera jME sans rotation : +Z)
 * </pre>
 */
public final class Main extends SimpleApplication {

    private static final Path DEFAULT_DATA = Path.of("..", "sources", "Genetics", "GeneticSpecies");

    /** Rendus qui trahissent la puce integree d'un portable a double carte. */
    private static final Pattern INTEGRATED = Pattern.compile(
            "Intel.*(HD|UHD|Iris)|AMD Radeon\\(TM\\) Graphics|Microsoft Basic Render", Pattern.CASE_INSENSITIVE);

    /** Distance a laquelle Espace ou E ouvre une porte (centre de la porte, en cellules). */
    private static final float DOOR_REACH = 3.5f;
    /** Distance a laquelle on actionne un interrupteur (une de ses cellules). */
    private static final float SWITCH_REACH = 2.5f;

    /** Action : ouvrir une porte proche, sinon actionner l'interrupteur le plus proche. */
    private void use() {
        if (scene.openDoorsNear(cam.getLocation(), DOOR_REACH) == 0) {
            scene.useSwitchNear(cam.getLocation(), SWITCH_REACH);
        }
    }

    private final Level level;
    private final Path shot;
    private final int shotFrame = Integer.getInteger("gs.frames", 30);
    private LevelScene scene;
    private PlayerMovement movement;
    private float walkSeconds = Float.parseFloat(System.getProperty("gs.walk", "0"));
    private int frames;

    private Main(Level level, Path shot) {
        this.level = level;
        this.shot = shot;
    }

    public static void main(String[] args) throws IOException {
        String number = args.length > 0 ? String.format(Locale.ROOT, "%02d", Integer.parseInt(args[0])) : "01";
        Path data = args.length > 1 ? Path.of(args[1]) : DEFAULT_DATA;
        Level level = Level.load(data, number);
        String shotProp = System.getProperty("gs.shot");

        Main app = new Main(level, shotProp == null ? null : Path.of(shotProp));
        AppSettings s = new AppSettings(true);
        s.setTitle("Genetic Species - niveau " + number);
        s.setResolution(1280, 720);
        s.setVSync(true);
        s.setGammaCorrection(false);
        app.setSettings(s);
        app.setShowSettings(false);
        app.setDisplayStatView(false);
        app.start();
    }

    @Override
    public void simpleInitApp() {
        String gpu = checkGpu();

        scene = new LevelScene(level, assetManager);
        long t0 = System.nanoTime();
        rootNode.attachChild(scene.build());
        scene.setSounds(new Sounds(level.samples(), rootNode));
        System.out.printf(Locale.ROOT, "Niveau %s construit en %d ms : %s%n", level.number(),
                (System.nanoTime() - t0) / 1_000_000, scene.stats());

        viewPort.setBackgroundColor(ColorRGBA.Black);
        cam.setFrustumPerspective(70f, (float) cam.getWidth() / cam.getHeight(), 0.05f, 400f);
        if (!"off".equals(System.getProperty("gs.shade"))) {
            // assombrissement a la distance calcule comme le jeu (en-tete du niveau, $5E626)
            FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
            fpp.addFilter(new ShadeFilter(level.map()));
            viewPort.addProcessor(fpp);
        }
        String camProp = System.getProperty("gs.cam");
        cam.setLocation(camProp != null ? parseVec(camProp) : scene.startPosition());
        String yawProp = System.getProperty("gs.yaw");
        float yaw = yawProp != null ? Float.parseFloat(yawProp) : scene.startYaw();
        cam.setRotation(new Quaternion().fromAngles(0, yaw * FastMath.DEG_TO_RAD, 0));
        flyCam.setDragToRotate(false);
        movement = new PlayerMovement(cam, scene);
        movement.register(inputManager);
        inputManager.addMapping("Ouvrir", new KeyTrigger(KeyInput.KEY_SPACE), new KeyTrigger(KeyInput.KEY_E));
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            if (pressed) {
                use();
            }
        }, "Ouvrir");
        if (Boolean.getBoolean("gs.open")) {
            System.out.println("Portes ouvertes au depart : " + scene.openDoorsNear(cam.getLocation(), DOOR_REACH));
        }
        if (Boolean.getBoolean("gs.use")) {
            System.out.println("Interrupteur actionne au depart : " + scene.useSwitchNear(cam.getLocation(), SWITCH_REACH));
        }

        BitmapText hud = new BitmapText(guiFont);
        hud.setText("Genetic Species - niveau " + level.number() + "   |   ZQSD/WASD, souris, Espace ou E : ouvrir / actionner, F : vol libre, Echap : quitter\n" + gpu);
        hud.setLocalTranslation(8, cam.getHeight() - 8, 0);
        guiNode.attachChild(hud);
        if (shot != null) {
            // capture propre pour la documentation ; l'avertissement reste dans la console
            guiNode.setCullHint(com.jme3.scene.Spatial.CullHint.Always);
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
        movement.update(tpf);
        scene.update(cam.getLocation());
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
