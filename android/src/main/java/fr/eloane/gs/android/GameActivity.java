package fr.eloane.gs.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import fr.eloane.gs.data.Level;
import fr.eloane.gs.engine.app.PadKeys;
import fr.eloane.gs.engine.audio.AudioRenderer;
import fr.eloane.gs.engine.input.InputManager;
import fr.eloane.gs.game.Main;
import fr.eloane.kit.audio.Mixer;
import fr.eloane.kit.audio.Speaker;
import fr.eloane.kit.audio.android.AndroidAudio;
import fr.eloane.kit.data.DiskSet;
import fr.eloane.kit.display.Button;
import fr.eloane.kit.display.Geometry;
import fr.eloane.kit.display.Mouse;
import fr.eloane.kit.display.Pad;
import fr.eloane.kit.display.TouchKey;
import fr.eloane.kit.display.android.GameScreen;
import fr.eloane.kit.launcher.android.PortDisks;
import fr.eloane.kit.launcher.android.PortLauncherActivity;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

/**
 * Le jeu sur Android : l'ecran de jeu du kit ({@link GameScreen}) - 3D a la resolution choisie,
 * pad tactile, manettes, options -, plein ecran, en paysage. Les fichiers du jeu ont ete trouves
 * (ou telecharges depuis Aminet) par {@link PortLauncherActivity}.
 *
 * <p>Pad tactile : la croix avance, recule et tourne ; FIRE tire ; OPEN ouvre portes et
 * interrupteurs ; ENTER valide (messages, terminaux, ascenseurs) ; PROBE lance la sonde ; ITEM
 * change d'objet en main ; MAP en haut a gauche ; MENU en haut a droite (Echap). Glisser sur
 * l'image tourne la vue.
 */
public final class GameActivity extends Activity {

    private static final List<TouchKey> TOUCH = List.of(
            TouchKey.action(Button.FIRE, "FIRE"),
            TouchKey.action(Button.FIRE2, "OPEN"),
            TouchKey.action(Button.X, "ENTER"),
            TouchKey.action(Button.Y, "PROBE"),
            TouchKey.action(Button.L, "ITEM"),
            TouchKey.top(Button.SELECT, "MAP", TouchKey.Place.TOP_LEFT),
            TouchKey.top(Button.START, "MENU", TouchKey.Place.TOP_RIGHT));

    private GameScreen screen;
    private Main game;
    private Speaker speaker;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        DiskSet disks = PortDisks.get(this);
        Path data = disks.root().orElse(null);
        if (data == null) {
            // processus recree directement sur le jeu, fichiers effaces entre-temps : retour au lanceur
            startActivity(new Intent(this, PortLauncherActivity.class));
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        // sauvegardes et preferences dans le stockage prive de l'appli
        System.setProperty("gs.home", new File(getFilesDir(), "sauvegardes").getAbsolutePath());
        // essais : les options -D du jeu PC passent en extras (gs.niveau, gs.intro...)
        Bundle extras = getIntent().getExtras();
        String number = "01";
        boolean intro = true;
        if (extras != null) {
            for (String key : extras.keySet()) {
                Object v = extras.get(key);
                if (key.startsWith("gs.") && v != null) {
                    System.setProperty(key, String.valueOf(v));
                }
            }
            String n = extras.getString("gs.niveau");
            if (n != null) {
                number = n.length() == 1 ? "0" + n : n;
                intro = false;
            }
        }
        try {
            Level level = Level.load(data, number);
            game = new Main(data, Main.availableLevels(data), level, null, intro);
        } catch (Exception e) {
            Log.e("geneticspecies", "fichiers du jeu illisibles", e);
            finish();
            return;
        }
        Mixer mixer = new Mixer();
        AudioRenderer audio = new AudioRenderer(mixer.rate());
        AudioRenderer.setCurrent(audio);
        mixer.add(audio);
        speaker = AndroidAudio.start(mixer);

        screen = new GameScreen(this, game, new Geometry(Main.WIDTH, Main.HEIGHT, 2), TOUCH);
        // glisser sur l'image : un quart de tour par demi-largeur d'ecran
        Mouse mouse = screen.mouse();
        double turn = Math.PI / 2 * 1024 / (getResources().getDisplayMetrics().widthPixels / 2.0);
        game.setInputSource(new PadKeys() {
            private double rest;

            @Override
            public void poll(InputManager in, Pad pad) {
                super.poll(in, pad);
                double[] d = mouse.takeMotion();
                if (mouse.held(Mouse.LEFT)) {
                    rest += d[0] * turn;                 // reste fractionnaire garde
                    int dx = (int) rest;
                    rest -= dx;
                    in.mouseMotionEvent(dx, 0, 0);
                } else {
                    rest = 0;
                }
            }
        });
        game.onStop(() -> runOnUiThread(this::finishAndRemoveTask));
        // clavier physique : Entree valide, Espace ouvre, Echap : menu, Tab : plan
        screen.input().bind(KeyEvent.KEYCODE_SPACE, Button.FIRE2).bind(KeyEvent.KEYCODE_ENTER, Button.X)
                .bind(KeyEvent.KEYCODE_CTRL_LEFT, Button.FIRE).bind(KeyEvent.KEYCODE_CTRL_RIGHT, Button.FIRE)
                .bind(KeyEvent.KEYCODE_TAB, Button.SELECT).bind(KeyEvent.KEYCODE_ESCAPE, Button.START)
                .bind(KeyEvent.KEYCODE_FORWARD_DEL, Button.Y);
        setContentView(screen.view());
        hideSystemBars();
    }

    @Override
    protected void onPause() {
        if (screen != null) {
            screen.onPause();
        }
        if (speaker != null) {
            speaker.pause(true);
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (speaker != null) {
            speaker.pause(false);
        }
        if (screen != null) {
            screen.onResume();
        }
        hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        if (speaker != null) {
            speaker.close();
            speaker = null;
        }
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    /** Retour : referme les options s'il y en a, sinon Echap (menu du jeu). */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (screen != null && screen.onBack()) {
            return;
        }
        if (game != null) {
            InputManager in = game.getInputManager();
            in.keyEvent(fr.eloane.gs.engine.input.KeyInput.KEY_ESCAPE, '\0', true);
            in.keyEvent(fr.eloane.gs.engine.input.KeyInput.KEY_ESCAPE, '\0', false);
        } else {
            finishAndRemoveTask();
        }
    }

    /** Options ouvertes : tout va a leur ecran ; sinon directions, tir et boutons vont au pad du kit. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (screen == null) {
            return super.dispatchKeyEvent(e);
        }
        if (screen.optionsOpen()) {
            return screen.onKey(e);
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            return super.dispatchKeyEvent(e);
        }
        return screen.onKey(e) || super.dispatchKeyEvent(e);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        return screen != null && screen.onMotion(e) || super.dispatchGenericMotionEvent(e);
    }

    /** Barres d'etat et de navigation cachees ; un glisse depuis le bord les rappelle un instant. */
    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController controller = decor.getWindowInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
}
