package fov.gs.jme;

import fov.gs.data.GameInstaller;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Premier lancement : le moteur est livre sans les fichiers du jeu. Cette fenetre propose de
 * telecharger les 19 archives officielles d'Aminet, ou d'indiquer un dossier qui contient
 * deja les archives ou le jeu. Le travail est fait par {@link GameInstaller}.
 */
final class SetupWindow {

    private static final boolean FRENCH = Locale.getDefault().getLanguage().equals("fr");
    private static final String SIZE = "180";

    private final CountDownLatch closed = new CountDownLatch(1);
    private final Path root;
    private JFrame frame;
    private final JButton download = new JButton(tr("Télécharger depuis Aminet (" + SIZE + " Mo)",
            "Download from Aminet (" + SIZE + " MB)"));
    private final JButton choose = new JButton(tr("J'ai déjà les fichiers…", "I already have the files…"));
    private final JButton quit = new JButton(tr("Quitter", "Quit"));
    private final JProgressBar bar = new JProgressBar(0, 1000);
    private final JLabel status = new JLabel(" ");
    private volatile Path result;
    private volatile boolean cancelled;
    private volatile boolean working;

    private SetupWindow(Path root) {
        this.root = root;
    }

    private static String tr(String fr, String en) {
        return FRENCH ? fr : en;
    }

    /** Dossier du moteur dans le compte du joueur. */
    private static Path home() {
        return GameSave.defaultFile().getParent();
    }

    /** Dossier des donnees deja connu : choisi auparavant ou installe ici ; null sinon. */
    static Path known() {
        try {
            Path chosen = home().resolve("donnees.txt");
            if (Files.exists(chosen)) {
                Path p = Path.of(Files.readString(chosen).strip());
                if (GameInstaller.isGameData(p)) {
                    return p;
                }
            }
            Path root = home().resolve("jeu");
            return GameInstaller.isInstalled(root) ? GameInstaller.dataDir(root) : null;
        } catch (IOException | RuntimeException e) {
            System.err.println("Dossier du jeu illisible : " + e.getMessage());
            return null;
        }
    }

    /** Affiche la fenetre et attend ; renvoie le dossier des donnees, null si le joueur quitte. */
    static Path ask() {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("Fichiers du jeu absents : " + GameInstaller.PAGE);
            return null;
        }
        SetupWindow w = new SetupWindow(home().resolve("jeu"));
        SwingUtilities.invokeLater(w::open);
        try {
            w.closed.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return w.result;
    }

    private void open() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
            // aspect par defaut
        }
        frame = new JFrame("Genetic Species");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stop();
            }
        });
        JLabel text = new JLabel("<html><body style='width:380px'>" + tr(
                "<b>Les fichiers du jeu ne sont pas installés.</b><br><br>"
                + "Ce programme ne contient que le moteur. Marble Eyes a publié le jeu complet "
                + "gratuitement sur Aminet, en 19 archives, pour un usage non commercial "
                + "(voir GS-Licence.Txt). Elles peuvent être téléchargées et extraites maintenant ; "
                + "il faut environ 350 Mo libres.",
                "<b>The game files are not installed.</b><br><br>"
                + "This program only contains the engine. Marble Eyes released the full game for free "
                + "on Aminet, as 19 archives, for non-commercial use (see GS-Licence.Txt). They can be "
                + "downloaded and extracted now; about 350 MB of free space is needed.")
                + "</body></html>");
        JLabel link = new JLabel("<html><a href=''>" + GameInstaller.PAGE + "</a></html>");
        link.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        link.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                try {
                    Desktop.getDesktop().browse(URI.create(GameInstaller.PAGE));
                } catch (IOException | RuntimeException x) {
                    status.setText(GameInstaller.PAGE);
                }
            }
        });
        bar.setVisible(false);
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));
        for (javax.swing.JComponent c : new javax.swing.JComponent[]{text, link, bar, status}) {
            c.setAlignmentX(0f);
            body.add(c);
            body.add(Box.createVerticalStrut(10));
        }
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(download);
        buttons.add(choose);
        buttons.add(quit);
        download.addActionListener(e -> start(null));
        choose.addActionListener(e -> choose());
        quit.addActionListener(e -> stop());
        frame.add(body, BorderLayout.CENTER);
        frame.add(buttons, BorderLayout.SOUTH);
        frame.getRootPane().setDefaultButton(download);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        String shot = System.getProperty("gs.installer.shot");
        if (shot != null) {
            capture(Path.of(shot));                        // essais et documentation
        }
        if (Boolean.getBoolean("gs.installer.auto")) {
            download.doClick();                            // essais : telechargement sans clic
        }
    }

    /** Image de la fenetre, dessinee par Swing (pas une capture de l'ecran). */
    private void capture(Path file) {
        java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(frame.getRootPane().getWidth(),
                frame.getRootPane().getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics g = im.createGraphics();
        frame.getRootPane().paint(g);
        g.dispose();
        try {
            javax.imageio.ImageIO.write(im, "png", file.toFile());
        } catch (IOException e) {
            System.err.println("Image non ecrite : " + e.getMessage());
        }
    }

    /** Annule l'installation en cours, ou ferme la fenetre. */
    private void stop() {
        if (working) {
            cancelled = true;
            status.setText(tr("Annulation…", "Cancelling…"));
        } else {
            close();
        }
    }

    private void close() {
        frame.dispose();
        closed.countDown();
    }

    private void choose() {
        JFileChooser fc = new JFileChooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle(tr("Dossier des archives GS-FullGame01 à 19, ou du jeu extrait",
                "Folder with the GS-FullGame01 to 19 archives, or the extracted game"));
        if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path dir = fc.getSelectedFile().toPath();
        Path game = GameInstaller.findGameData(dir);
        if (game != null) {
            try {
                Files.createDirectories(home());
                Files.writeString(home().resolve("donnees.txt"), game.toAbsolutePath().toString());
            } catch (IOException e) {
                System.err.println("Choix du dossier non retenu : " + e.getMessage());
            }
            result = game;
            close();
        } else if (GameInstaller.hasArchives(dir)) {
            start(dir);
        } else {
            JOptionPane.showMessageDialog(frame, tr(
                    "Ce dossier ne contient ni les 19 archives GS-FullGame, ni le jeu extrait.",
                    "This folder has neither the 19 GS-FullGame archives nor the extracted game."),
                    "Genetic Species", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void start(Path local) {
        working = true;
        cancelled = false;
        download.setEnabled(false);
        choose.setEnabled(false);
        quit.setText(tr("Annuler", "Cancel"));
        bar.setVisible(true);
        frame.pack();
        Thread t = new Thread(() -> {
            Path done = null;
            String error = null;
            try {
                done = new GameInstaller(root, this::progress, () -> cancelled).install(local);
            } catch (IOException | RuntimeException e) {
                System.err.println("Installation : " + e);
                error = cancelled ? tr("Interrompu : l'installation reprendra où elle en était.",
                        "Stopped: the installation will resume where it left off.")
                        : tr("Échec : ", "Failed: ") + (e.getMessage() == null ? e.toString() : e.getMessage());
            }
            finished(done, error);
        }, "installation");
        t.setDaemon(true);
        t.start();
    }

    private void finished(Path done, String error) {
        SwingUtilities.invokeLater(() -> {
            working = false;
            if (done != null) {
                result = done;
                close();
                return;
            }
            status.setText(error);
            download.setEnabled(true);
            choose.setEnabled(true);
            quit.setText(tr("Quitter", "Quit"));
        });
    }

    private long shownAt;

    private void progress(int archive, boolean extracting, long done, long total) {
        long now = System.nanoTime();
        if (now - shownAt < 50_000_000L) {
            return;
        }
        shownAt = now;
        double part = total > 0 ? (double) done / total : 0;
        // telechargement : 9/10 de l'archive, extraction : le reste
        double all = (archive - 1 + (extracting ? 0.9 + part / 10 : part * 0.9)) / GameInstaller.ARCHIVES;
        String text = (extracting ? tr("Extraction", "Extracting") : tr("Téléchargement", "Downloading"))
                + tr(" de l'archive ", " archive ") + archive + " / " + GameInstaller.ARCHIVES
                + (extracting || total <= 0 ? "" : String.format(" (%.1f / %.1f " + tr("Mo", "MB") + ")",
                        done / 1e6, total / 1e6));
        SwingUtilities.invokeLater(() -> {
            bar.setValue((int) (all * 1000));
            if (!cancelled) {
                status.setText(text);
            }
        });
    }
}
