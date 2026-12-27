package fr.eloane.gs.data;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Animation d'introduction {@code GS-Anim.Cdxl}, au format CDXL standard (« PAN ») de
 * Commodore, jouee par cdgsxl (Playanim) avec les options du script de lancement
 * {@code multipal ... xlspeed=280 lores}. L'archive la livre decoupee en {@code GS-AnimA.SPL}
 * a {@code GS-AnimJ.SPL} (JoinAnim les recolle) : la lecture enchaine les morceaux sans rien
 * ecrire sur disque.
 *
 * <p>Chaque image est un bloc : en-tete de 32 octets (type, info, LONG taille du bloc, LONG
 * taille du precedent, LONG numero, WORD largeur, WORD hauteur, BYTE reserve, BYTE plans,
 * WORD taille de palette, WORD taille du son), palette en mots 0RGB de 4 bits, image en
 * plans non entrelaces (lignes arrondies a 16 pixels), puis le son (8 bits signes, mono),
 * puis du remplissage. Ici : 275 x 140 en HAM8 (64 couleurs de base, 2 bits de commande).
 */
public final class Cdxl implements Closeable {

    /** Frequence du son : 1770 octets par image a xlspeed=280 Ko/s pour des blocs de 45698 octets. */
    public static final int AUDIO_RATE = 11025;

    /** Image decodee : pixels 0xRRGGBB ligne par ligne, et son de l'image. */
    public record Frame(int number, int width, int height, int[] rgb, byte[] audio) {
    }

    private final List<RandomAccessFile> parts = new ArrayList<>();
    private final List<Long> partStart = new ArrayList<>();
    private final List<Long> frames = new ArrayList<>();
    private long length;

    private Cdxl(List<Path> files) throws IOException {
        for (Path p : files) {
            RandomAccessFile f = new RandomAccessFile(p.toFile(), "r");
            parts.add(f);
            partStart.add(length);
            length += f.length();
        }
        byte[] h = new byte[32];
        long o = 0;
        while (o + 32 <= length) {
            read(o, h, 32);
            long size = Bytes.s32(h, 2) & 0xFFFFFFFFL;
            if (size < 32 || h[0] == 0) {
                break;
            }
            frames.add(o);
            o += size;
        }
    }

    /** Animation du dossier : GS-Anim.Cdxl, sinon les morceaux GS-AnimA.SPL... ; null sinon. */
    public static Cdxl open(Path dataDir) throws IOException {
        Path whole = dataDir.resolve("GS-Anim.Cdxl");
        if (Files.exists(whole)) {
            return new Cdxl(List.of(whole));
        }
        List<Path> split = new ArrayList<>();
        for (char c = 'A'; c <= 'Z'; c++) {
            Path p = dataDir.resolve("GS-Anim" + c + ".SPL");
            if (!Files.exists(p)) {
                break;
            }
            split.add(p);
        }
        return split.isEmpty() ? null : new Cdxl(split);
    }

    public int frameCount() {
        return frames.size();
    }

    private void read(long offset, byte[] dst, int len) throws IOException {
        int done = 0;
        while (done < len) {
            int i = parts.size() - 1;
            while (i > 0 && partStart.get(i) > offset + done) {
                i--;
            }
            RandomAccessFile f = parts.get(i);
            long local = offset + done - partStart.get(i);
            f.seek(local);
            int n = (int) Math.min(len - done, f.length() - local);
            if (n <= 0) {
                throw new IOException("fin de l'animation a l'octet " + (offset + done));
            }
            f.readFully(dst, done, n);
            done += n;
        }
    }

    /** Image {@code k} (0 = premiere), decodee en couleurs. */
    public synchronized Frame frame(int k) throws IOException {
        long o = frames.get(k);
        byte[] h = new byte[32];
        read(o, h, 32);
        int size = Bytes.s32(h, 2);
        byte[] c = new byte[size];
        read(o, c, size);
        int info = c[1] & 0xFF;
        int w = Bytes.u16(c, 14);
        int hgt = Bytes.u16(c, 16);
        int planes = c[19] & 0xFF;
        int palSize = Bytes.u16(c, 20);
        int sound = Bytes.u16(c, 22);
        int colours = palSize / 2;
        int[] pal = new int[Math.max(1, colours)];
        for (int i = 0; i < colours; i++) {
            int v = Bytes.u16(c, 32 + 2 * i);
            pal[i] = ((v >> 8) & 15) * 17 << 16 | ((v >> 4) & 15) * 17 << 8 | (v & 15) * 17;
        }
        int rowBytes = (w + 15) / 16 * 2;
        int plane = rowBytes * hgt;
        int video = 32 + palSize;
        Bytes.require(c, video, plane * planes + sound, "image CDXL " + k);
        boolean ham = planes == 8 && colours == 64 || (info & 0x0F) == 2;
        int[] rgb = new int[w * hgt];
        for (int y = 0; y < hgt; y++) {
            int r = 0;
            int g = 0;
            int b = 0;
            for (int x = 0; x < w; x++) {
                int byteIndex = video + y * rowBytes + (x >> 3);
                int bit = 0x80 >> (x & 7);
                int v = 0;
                for (int p = 0; p < planes; p++) {
                    if ((c[byteIndex + p * plane] & bit) != 0) {
                        v |= 1 << p;
                    }
                }
                if (!ham) {
                    rgb[y * w + x] = pal[v % pal.length];
                    continue;
                }
                int d = (v & 63) << 2 | (v & 63) >> 4;      // 6 bits -> 8 bits
                switch (v >> 6) {
                    case 0 -> {
                        int col = pal[v & 63];
                        r = col >> 16 & 0xFF;
                        g = col >> 8 & 0xFF;
                        b = col & 0xFF;
                    }
                    case 1 -> b = d;
                    case 2 -> r = d;
                    default -> g = d;
                }
                rgb[y * w + x] = r << 16 | g << 8 | b;
            }
        }
        byte[] audio = java.util.Arrays.copyOfRange(c, video + plane * planes, video + plane * planes + sound);
        return new Frame(Bytes.s32(h, 10), w, hgt, rgb, audio);
    }

    /** Images par seconde : son de chaque image joue a {@link #AUDIO_RATE}. */
    public float frameRate(Frame f) {
        return f.audio().length == 0 ? 6.25f : AUDIO_RATE / (float) f.audio().length;
    }

    @Override
    public void close() throws IOException {
        for (RandomAccessFile f : parts) {
            f.close();
        }
    }
}
