package fr.eloane.gs.engine.app;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.audio.AudioRenderer;
import fr.eloane.gs.engine.audio.Listener;
import fr.eloane.gs.engine.font.BitmapFont;
import fr.eloane.gs.engine.input.FlyByCamera;
import fr.eloane.gs.engine.input.InputManager;
import fr.eloane.gs.engine.renderer.Camera;
import fr.eloane.gs.engine.renderer.GlRenderer;
import fr.eloane.gs.engine.renderer.RenderManager;
import fr.eloane.gs.engine.renderer.ViewPort;
import fr.eloane.gs.engine.scene.Node;
import fr.eloane.kit.display.DisplaySettings;
import fr.eloane.kit.display.Frame;
import fr.eloane.kit.display.Gl;
import fr.eloane.kit.display.GlGame;
import fr.eloane.kit.display.Pad;

/**
 * Le jeu sur le kit : 50 pas par seconde ({@link #step}), chacun distribuant les entrees,
 * appelant {@link #simpleUpdate} puis les controles de la scene ; l'image est tracee par
 * {@link GlRenderer} quand le kit la demande. Memes membres que la SimpleApplication de jME.
 */
public abstract class SimpleApplication implements GlGame {

    /** Action de sortie de jME (Echap) : absente ici, le jeu la retire s'il la trouve. */
    public static final String INPUT_MAPPING_EXIT = "SIMPLEAPP_Exit";

    /** Duree d'un pas du jeu. */
    public static final float STEP = 0.02f;

    /** Sources d'entree de la plateforme (souris, pad, ecran tactile), lues a chaque pas. */
    public interface InputSource {
        void poll(InputManager input, Pad pad);
    }

    protected final Camera cam;
    protected final ViewPort viewPort;
    protected final Node rootNode = new Node("Root Node");
    protected final Node guiNode = new Node("Gui Node");
    protected final InputManager inputManager = new InputManager();
    protected final FlyByCamera flyCam;
    protected final AssetManager assetManager = new AssetManager();
    protected final BitmapFont guiFont = new BitmapFont(2);
    protected final Listener listener;
    protected final GlRenderer renderer = new GlRenderer();
    protected final RenderManager renderManager = new RenderManager(renderer);
    private InputSource inputSource = (in, pad) -> { };
    private Runnable onStop = () -> { };
    private boolean initialized;
    private volatile boolean stopped;

    protected SimpleApplication(int width, int height) {
        cam = new Camera(width, height);
        cam.setFrustumPerspective(45f, (float) width / height, 1f, 1000f);
        viewPort = new ViewPort(cam);
        flyCam = new FlyByCamera(cam, inputManager);
        listener = AudioRenderer.current().listener();
        guiNode.setQueueBucket(fr.eloane.gs.engine.renderer.queue.RenderQueue.Bucket.Gui);
        guiNode.setCullHint(fr.eloane.gs.engine.scene.Spatial.CullHint.Never);
    }

    /** Une fois, au premier pas : construire la scene. */
    public abstract void simpleInitApp();

    /** A chaque pas. */
    public void simpleUpdate(float tpf) {
    }

    public void setInputSource(InputSource s) {
        inputSource = s;
    }

    /** Ce que fait la plateforme quand le jeu s'arrete (fermer la fenetre, finir l'activite). */
    public void onStop(Runnable r) {
        onStop = r;
    }

    public InputManager getInputManager() {
        return inputManager;
    }

    public Camera getCamera() {
        return cam;
    }

    public boolean isStopped() {
        return stopped;
    }

    /** Quitte le jeu. */
    public void stop() {
        if (!stopped) {
            stopped = true;
            AudioRenderer.current().stopAll();
            onStop.run();
        }
    }

    /** Sans effet : pas de compteur d'images a l'ecran. */
    public void setDisplayFps(boolean on) {
    }

    public void setDisplayStatView(boolean on) {
    }

    // ------------------------------------------------------------------ kit

    @Override
    public void step(Pad pad) {
        if (stopped) {
            return;
        }
        if (!initialized) {
            initialized = true;
            simpleInitApp();
        }
        inputSource.poll(inputManager, pad);
        inputManager.update(STEP);
        simpleUpdate(STEP);
        rootNode.updateLogicalState(STEP);
        guiNode.updateLogicalState(STEP);
        listener.setLocation(cam.getLocation());
        listener.setRotation(cam.getRotation());
        AudioRenderer.current().update();
    }

    @Override
    public void glInit(Gl gl) {
        renderer.init(gl);
    }

    @Override
    public boolean scene() {
        return initialized && !stopped;
    }

    @Override
    public void render(Gl gl, int width, int height, DisplaySettings.Render3D mode) {
        renderer.render(cam, viewPort, renderManager, rootNode, guiNode, width, height);
    }

    @Override
    public Frame frame() {
        return null;
    }

    @Override
    public void paused(boolean on) {
        AudioRenderer.current().pauseAll(on);
        if (on) {
            inputManager.releaseAll();
        }
    }

    @Override
    public void close() {
        AudioRenderer.current().stopAll();
    }
}
