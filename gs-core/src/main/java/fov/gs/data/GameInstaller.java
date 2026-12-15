package fov.gs.data;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

/**
 * Installe les fichiers du jeu sur la machine du joueur, a partir des 19 archives que Marble
 * Eyes a publiees sur Aminet : le moteur ne les contient ni ne les redistribue. Les archives
 * sont telechargees (ou prises dans un dossier du joueur), verifiees par leurs CRC puis
 * decompressees. Une installation interrompue reprend ou elle s'etait arretee.
 */
public final class GameInstaller {

    public static final int ARCHIVES = 19;
    /** Page de la publication officielle. */
    public static final String PAGE = "https://aminet.net/package/game/actio/GS-FullGame01";
    private static final String SITE = "https://aminet.net/game/actio/";
    private static final int ATTEMPTS = 3;
    private static final int TIMEOUT_MS = 30_000;

    /** Avancement, appele depuis le fil de l'installation. */
    public interface Progress {
        /** Octets faits et au total pour l'archive en cours ; {@code total} negatif : taille inconnue. */
        void update(int archive, boolean extracting, long done, long total);
    }

    private final Path root;
    private final String site;
    private final Progress progress;
    private final BooleanSupplier cancelled;

    public GameInstaller(Path root, Progress progress, BooleanSupplier cancelled) {
        this(root, SITE, progress, cancelled);
    }

    GameInstaller(Path root, String site, Progress progress, BooleanSupplier cancelled) {
        this.root = root;
        this.site = site;
        this.progress = progress;
        this.cancelled = cancelled;
    }

    static String archiveName(int n) {
        return String.format(Locale.ROOT, "GS-FullGame%02d.lha", n);
    }

    /** Dossier des donnees d'une installation faite dans {@code root}. */
    public static Path dataDir(Path root) {
        return root.resolve("GeneticSpecies");
    }

    /** Vrai si les 19 archives ont ete decompressees dans {@code root}. */
    public static boolean isInstalled(Path root) throws IOException {
        return extracted(root).size() == ARCHIVES && isGameData(dataDir(root));
    }

    /** Vrai si {@code dir} contient les fichiers du jeu. */
    public static boolean isGameData(Path dir) {
        return List.of(GameMenus.FILE, "Level01.Map", "Level39.Map", "Stage00.English", "Stage03.English").stream()
                .allMatch(f -> Files.isRegularFile(dir.resolve(f)));
    }

    /** Dossier du jeu dans ce qu'a choisi le joueur (lui-meme ou un sous-dossier), ou null. */
    public static Path findGameData(Path chosen) {
        for (Path p : List.of(chosen, chosen.resolve("GeneticSpecies"), chosen.resolve("Genetics/GeneticSpecies"))) {
            if (isGameData(p)) {
                return p;
            }
        }
        return null;
    }

    /** Vrai si {@code dir} contient les 19 archives. */
    public static boolean hasArchives(Path dir) {
        for (int n = 1; n <= ARCHIVES; n++) {
            if (!Files.isRegularFile(dir.resolve(archiveName(n)))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Installe le jeu et renvoie le dossier des donnees.
     *
     * @param local dossier ou se trouvent deja les archives (laissees intactes), null pour
     *              les telecharger ; une archive telechargee est supprimee une fois extraite
     */
    public Path install(Path local) throws IOException {
        Files.createDirectories(root);
        TreeSet<Integer> done = extracted(root);
        for (int n = 1; n <= ARCHIVES; n++) {
            if (done.contains(n)) {
                continue;
            }
            if (local != null) {
                extract(n, local.resolve(archiveName(n)));
            } else {
                downloadAndExtract(n);
            }
            Files.writeString(root.resolve(RECORD), n + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        if (!isGameData(dataDir(root))) {
            Files.deleteIfExists(root.resolve(RECORD));
            throw new IOException("les archives ne contiennent pas les fichiers attendus");
        }
        return dataDir(root);
    }

    private static final String RECORD = "archives-extraites.txt";

    private static TreeSet<Integer> extracted(Path root) throws IOException {
        TreeSet<Integer> out = new TreeSet<>();
        Path f = root.resolve(RECORD);
        if (Files.exists(f)) {
            for (String l : Files.readAllLines(f)) {
                if (l.matches("\\d{1,2}")) {
                    out.add(Integer.parseInt(l));
                }
            }
        }
        return out;
    }

    private void downloadAndExtract(int n) throws IOException {
        Path file = root.resolve(archiveName(n));
        for (int attempt = 1; ; attempt++) {
            try {
                if (!Files.exists(file)) {
                    download(n, file);
                }
                extract(n, file);
                Files.delete(file);
                return;
            } catch (InterruptedIOException e) {
                if (cancelled.getAsBoolean() || attempt == ATTEMPTS) {
                    throw e;
                }
            } catch (IOException e) {
                Files.deleteIfExists(file);                // archive abimee : on la reprend
                if (attempt == ATTEMPTS) {
                    throw e;
                }
            }
        }
    }

    /** Telecharge dans un fichier « .part », repris s'il existe deja. */
    private void download(int n, Path file) throws IOException {
        Path part = file.resolveSibling(file.getFileName() + ".part");
        long have = Files.exists(part) ? Files.size(part) : 0;
        HttpURLConnection c = (HttpURLConnection) URI.create(site + archiveName(n)).toURL().openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        if (have > 0) {
            c.setRequestProperty("Range", "bytes=" + have + "-");
        }
        try {
            int status = c.getResponseCode();
            if (status == 416) {                           // reprise impossible : on recommence
                Files.delete(part);
                throw new IOException(archiveName(n) + " : reprise refusee");
            }
            if (status != 200 && status != 206) {
                throw new IOException(archiveName(n) + " : reponse HTTP " + status);
            }
            if (status == 200) {
                have = 0;
            }
            long length = c.getContentLengthLong();
            long total = length < 0 ? -1 : have + length;
            try (InputStream in = c.getInputStream();
                    OutputStream out = have > 0 ? Files.newOutputStream(part, StandardOpenOption.APPEND)
                            : Files.newOutputStream(part)) {
                byte[] buf = new byte[1 << 16];
                for (int r; (r = in.read(buf)) >= 0; ) {
                    checkCancelled();
                    out.write(buf, 0, r);
                    have += r;
                    progress.update(n, false, have, total);
                }
            }
            if (total >= 0 && have != total) {
                throw new IOException(archiveName(n) + " : telechargement incomplet");
            }
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            c.disconnect();
        }
    }

    /** Decompresse le jeu, son manuel et sa licence ; les outils Amiga sont laisses de cote. */
    private void extract(int n, Path archive) throws IOException {
        long total = Files.size(archive);
        long done = 0;
        Path base = root.toAbsolutePath().normalize();
        try (LhaArchive a = new LhaArchive(archive)) {
            for (LhaArchive.Entry e = a.next(); e != null; e = a.next()) {
                checkCancelled();
                progress.update(n, true, done, total);
                done += e.packedSize();
                String name = e.name();
                if (name.endsWith("/") || !name.startsWith("GeneticSpecies/") && !name.startsWith("Manual/")
                        && !name.equals("GS-Licence.Txt")) {
                    continue;
                }
                Path target = base.resolve(name).normalize();
                if (!target.startsWith(base)) {
                    throw new IOException("nom de fichier refuse : " + name);
                }
                Files.createDirectories(target.getParent());
                try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(target), 1 << 16)) {
                    a.extract(out);
                }
            }
        }
        progress.update(n, true, total, total);
    }

    private void checkCancelled() throws InterruptedIOException {
        if (cancelled.getAsBoolean()) {
            throw new InterruptedIOException("installation annulee");
        }
    }
}
