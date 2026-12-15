package fov.gs.data;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Lecture sequentielle d'une archive LHA : en-tetes de niveau 0 et methodes {@code -lh0-}
 * (copie) et {@code -lh5-} (fenetre de 8 Ko et codes de Huffman), les seules qu'utilisent les
 * 19 archives {@code GS-FullGameNN.lha} d'Aminet. Le CRC-16 de chaque fichier est verifie.
 */
public final class LhaArchive implements AutoCloseable {

    /** Fichier de l'archive ; {@code name} avec des « / » comme separateurs. */
    public record Entry(String name, String method, long packedSize, long size, int crc) {
    }

    private final InputStream in;
    private Entry current;
    /** Octets compresses de l'entree courante pas encore lus. */
    private long left;

    public LhaArchive(Path file) throws IOException {
        this(new BufferedInputStream(Files.newInputStream(file), 1 << 16));
    }

    public LhaArchive(InputStream in) {
        this.in = in;
    }

    /** Entree suivante, ou null a la fin de l'archive. */
    public Entry next() throws IOException {
        while (left > 0) {
            long n = in.skip(left);
            if (n <= 0) {
                packedByte();
                n = 0;
            }
            left -= n;
        }
        int length = in.read();
        if (length <= 0) {
            current = null;
            return null;
        }
        byte[] h = in.readNBytes(length + 1);              // somme de controle, puis l'en-tete
        if (h.length != length + 1 || length < 22) {
            throw new EOFException("archive LHA tronquee");
        }
        int sum = 0;
        for (int i = 1; i < h.length; i++) {
            sum += h[i] & 0xFF;
        }
        if ((sum & 0xFF) != (h[0] & 0xFF)) {
            throw new IOException("en-tete LHA abime");
        }
        if (h[19] != 0) {
            throw new IOException("en-tete LHA de niveau " + h[19] + " non gere");
        }
        int nameLength = h[20] & 0xFF;
        if (21 + nameLength + 2 > h.length) {
            throw new IOException("en-tete LHA abime");
        }
        String name = new String(h, 21, nameLength, StandardCharsets.ISO_8859_1);
        int comment = name.indexOf('\0');                  // commentaire AmigaDOS apres le nom
        if (comment >= 0) {
            name = name.substring(0, comment);
        }
        int crc = (h[21 + nameLength] & 0xFF) | (h[22 + nameLength] & 0xFF) << 8;
        current = new Entry(name.replace('\\', '/'), new String(h, 1, 5, StandardCharsets.ISO_8859_1),
                le32(h, 6), le32(h, 10), crc);
        left = current.packedSize();
        return current;
    }

    private static long le32(byte[] b, int o) {
        return (b[o] & 0xFFL) | (b[o + 1] & 0xFFL) << 8 | (b[o + 2] & 0xFFL) << 16 | (b[o + 3] & 0xFFL) << 24;
    }

    /** Decompresse l'entree courante ; echoue si son CRC ne correspond pas. */
    public void extract(OutputStream out) throws IOException {
        Sink sink = new Sink(out);
        switch (current.method()) {
            case "-lh0-" -> {
                for (long i = 0; i < current.size(); i++) {
                    sink.put(packedByte());
                }
            }
            case "-lh5-" -> new Lh5().decode(sink, current.size());
            default -> throw new IOException("methode LHA " + current.method() + " non geree");
        }
        sink.flush();
        if (sink.crc != current.crc()) {
            throw new IOException("CRC incorrect : " + current.name());
        }
    }

    private int packedByte() throws IOException {
        int b = left > 0 ? in.read() : -1;
        if (b < 0) {
            throw new EOFException("archive LHA tronquee");
        }
        left--;
        return b;
    }

    @Override
    public void close() throws IOException {
        in.close();
    }

    private static final int[] CRC = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            int c = i;
            for (int k = 0; k < 8; k++) {
                c = (c & 1) != 0 ? c >>> 1 ^ 0xA001 : c >>> 1;
            }
            CRC[i] = c;
        }
    }

    /** Sortie : fenetre glissante de 8 Ko, qui sert aussi de tampon, et CRC. */
    private static final class Sink {
        private static final int SIZE = 1 << 13;
        final byte[] window = new byte[SIZE];
        final OutputStream out;
        int at;
        int crc;

        Sink(OutputStream out) {
            this.out = out;
            java.util.Arrays.fill(window, (byte) ' ');
        }

        void put(int b) throws IOException {
            window[at++] = (byte) b;
            if (at == SIZE) {
                flush();
            }
        }

        void flush() throws IOException {
            for (int i = 0; i < at; i++) {
                crc = crc >>> 8 ^ CRC[(crc ^ window[i]) & 0xFF];
            }
            out.write(window, 0, at);
            at = 0;
        }
    }

    /** Decodeur -lh5- : blocs de codes de Huffman, litteraux et renvois de 3 a 256 octets. */
    private final class Lh5 {
        private static final int LITERALS = 510;
        private static final int POSITIONS = 14;
        private static final int LENGTHS = 19;

        private int bits;
        private int count;

        private final Huffman codes = new Huffman(LITERALS);
        private final Huffman positions = new Huffman(POSITIONS);
        private final Huffman lengths = new Huffman(LENGTHS);

        /** Les 16 bits suivants, sans les consommer ; des zeros apres la fin des donnees. */
        private int peek16() throws IOException {
            while (count < 16) {
                bits = bits << 8 | (left > 0 ? packedByte() : 0);
                count += 8;
            }
            return bits >>> count - 16 & 0xFFFF;
        }

        private int read(int n) throws IOException {
            if (n == 0) {
                return 0;
            }
            int v = peek16() >>> 16 - n;
            count -= n;
            return v;
        }

        private int symbol(Huffman h) throws IOException {
            int v = h.table[peek16()];
            if (v < 0) {
                throw new IOException("donnees LHA abimees");
            }
            count -= h.length[v];
            return v;
        }

        void decode(Sink out, long size) throws IOException {
            long done = 0;
            int block = 0;
            while (done < size) {
                if (block == 0) {
                    if (left == 0 && count < 16) {
                        throw new EOFException("archive LHA tronquee");
                    }
                    block = read(16);
                    if (block == 0) {
                        throw new IOException("donnees LHA abimees");
                    }
                    readLengths(lengths, LENGTHS, 5, 3);
                    readCodes();
                    readLengths(positions, POSITIONS, 4, -1);
                }
                block--;
                int c = symbol(codes);
                if (c < 256) {
                    out.put(c);
                    done++;
                    continue;
                }
                int p = symbol(positions);
                int distance = p == 0 ? 0 : (1 << p - 1) + read(p - 1);
                int from = out.at - distance - 1;
                for (int n = c - 253; n > 0 && done < size; n--, done++) {
                    out.put(out.window[from++ & Sink.SIZE - 1]);
                }
            }
        }

        private void readLengths(Huffman h, int max, int bitsOfCount, int special) throws IOException {
            int n = read(bitsOfCount);
            if (n == 0) {
                h.single(read(bitsOfCount));
                return;
            }
            if (n > max) {
                throw new IOException("donnees LHA abimees");
            }
            java.util.Arrays.fill(h.length, 0);
            int i = 0;
            while (i < n) {
                int len = read(3);
                if (len == 7) {
                    while (read(1) == 1) {
                        len++;
                    }
                }
                h.length[i++] = len;
                if (i == special) {
                    i += read(2);
                }
            }
            h.build();
        }

        private void readCodes() throws IOException {
            int n = read(9);
            if (n == 0) {
                codes.single(read(9));
                return;
            }
            if (n > LITERALS) {
                throw new IOException("donnees LHA abimees");
            }
            java.util.Arrays.fill(codes.length, 0);
            int i = 0;
            while (i < n) {
                int c = symbol(lengths);
                if (c > 2) {
                    codes.length[i++] = c - 2;
                } else {
                    i += c == 0 ? 1 : c == 1 ? read(4) + 3 : read(9) + 20;
                }
            }
            codes.build();
        }
    }

    /** Codes canoniques : table directe des 16 bits a venir vers le symbole. */
    private static final class Huffman {
        final int[] length;
        final short[] table = new short[1 << 16];

        Huffman(int symbols) {
            length = new int[symbols];
        }

        /** Bloc a un seul symbole, code sur zero bit. */
        void single(int symbol) throws IOException {
            if (symbol >= length.length) {
                throw new IOException("donnees LHA abimees");
            }
            java.util.Arrays.fill(length, 0);
            java.util.Arrays.fill(table, (short) symbol);
        }

        void build() throws IOException {
            int at = 0;
            for (int len = 1; len <= 16; len++) {
                for (int s = 0; s < length.length; s++) {
                    if (length[s] == len) {
                        int end = at + (1 << 16 - len);
                        if (end > table.length) {
                            throw new IOException("donnees LHA abimees");
                        }
                        java.util.Arrays.fill(table, at, end, (short) s);
                        at = end;
                    }
                }
            }
            java.util.Arrays.fill(table, at, table.length, (short) -1);
        }
    }
}
