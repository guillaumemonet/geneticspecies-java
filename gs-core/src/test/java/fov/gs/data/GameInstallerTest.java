package fov.gs.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Lecture LHA et installation ; avec -Dgs.archives et -Dgs.data, comparaison aux vrais fichiers. */
class GameInstallerTest {

    private static byte[] stored(String name, byte[] content, int crc) {
        byte[] n = name.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        byte[] h = new byte[24 + n.length];
        h[0] = (byte) (22 + n.length);
        System.arraycopy("-lh0-".getBytes(), 0, h, 2, 5);
        for (int i = 0; i < 4; i++) {
            h[7 + i] = (byte) (content.length >> 8 * i);
            h[11 + i] = (byte) (content.length >> 8 * i);
        }
        h[21] = (byte) n.length;
        System.arraycopy(n, 0, h, 22, n.length);
        h[22 + n.length] = (byte) crc;
        h[23 + n.length] = (byte) (crc >> 8);
        for (int i = 2; i < h.length; i++) {
            h[1] += h[i];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(h);
        out.writeBytes(content);
        out.write(0);
        return out.toByteArray();
    }

    @Test
    void copieEtCrc() throws IOException {
        byte[] text = "123456789".getBytes();              // CRC-16/ARC connu : BB3D
        try (LhaArchive a = new LhaArchive(new ByteArrayInputStream(stored("A\\b.txt", text, 0xBB3D)))) {
            assertEquals("A/b.txt", a.next().name());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            a.extract(out);
            assertEquals("123456789", out.toString());
            assertEquals(null, a.next());
        }
        try (LhaArchive a = new LhaArchive(new ByteArrayInputStream(stored("b", text, 0xBB3C)))) {
            a.next();
            assertThrows(IOException.class, () -> a.extract(new ByteArrayOutputStream()));
        }
    }

    @Test
    void nomHorsDuDossierRefuse(@TempDir Path tmp) throws IOException {
        Path src = Files.createDirectory(tmp.resolve("src"));
        Files.write(src.resolve("GS-FullGame01.lha"),
                stored("GeneticSpecies\\..\\..\\x.txt", "123456789".getBytes(), 0xBB3D));
        GameInstaller g = new GameInstaller(tmp.resolve("jeu"), (n, x, d, t) -> { }, () -> false);
        assertThrows(IOException.class, () -> g.install(src));
        assertFalse(Files.exists(tmp.resolve("x.txt")));
    }

    /** Serveur local avec les vraies archives : telechargement, coupure, reprise, extraction. */
    @Test
    void vraiesArchives(@TempDir Path tmp) throws IOException {
        String archives = System.getProperty("gs.archives");
        String data = System.getProperty("gs.data");
        assumeTrue(archives != null && data != null, "-Dgs.archives et -Dgs.data non fournis");
        Path dir = Path.of(archives);
        assertTrue(GameInstaller.hasArchives(dir));
        AtomicInteger resumed = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", x -> {
            byte[] b = Files.readAllBytes(dir.resolve(x.getRequestURI().getPath().substring(1)));
            String range = x.getRequestHeaders().getFirst("Range");
            int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
            if (from > 0) {
                resumed.incrementAndGet();
            }
            x.sendResponseHeaders(from > 0 ? 206 : 200, b.length - from);
            try (var out = x.getResponseBody()) {
                out.write(b, from, b.length - from);
            } catch (IOException e) {
                // client parti : c'est la coupure du test
            }
        });
        server.start();
        try {
            String site = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            Path root = tmp.resolve("jeu");
            boolean[] stop = {false};
            GameInstaller first = new GameInstaller(root, site,
                    (n, x, d, t) -> stop[0] = n == 2 && !x && d > 1_000_000, () -> stop[0]);
            assertThrows(IOException.class, () -> first.install(null));
            assertFalse(GameInstaller.isInstalled(root));
            Path got = new GameInstaller(root, site, (n, x, d, t) -> { }, () -> false).install(null);
            assertEquals(1, resumed.get(), "archive 2 reprise");
            assertTrue(GameInstaller.isInstalled(root));
            int compared = 0;
            try (Stream<Path> s = Files.walk(got)) {
                for (Path p : (Iterable<Path>) s.filter(Files::isRegularFile)::iterator) {
                    assertEquals(-1, Files.mismatch(p, Path.of(data).resolve(got.relativize(p).toString())), p.toString());
                    compared++;
                }
            }
            System.out.println(compared + " fichiers identiques");
            assertTrue(compared > 150);
            try (Stream<Path> s = Files.list(root)) {
                assertEquals(List.of(), s.filter(p -> p.toString().contains(".lha")).toList());
            }
        } finally {
            server.stop(0);
        }
    }
}
