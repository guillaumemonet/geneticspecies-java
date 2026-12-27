package fr.eloane.gs.data;

/** Lectures gros-boutistes (68000) dans un tableau d'octets. */
final class Bytes {

    private Bytes() {
    }

    static int u8(byte[] d, int o) {
        return d[o] & 0xFF;
    }

    static int u16(byte[] d, int o) {
        return (d[o] & 0xFF) << 8 | (d[o + 1] & 0xFF);
    }

    static int s32(byte[] d, int o) {
        return (d[o] & 0xFF) << 24 | (d[o + 1] & 0xFF) << 16 | (d[o + 2] & 0xFF) << 8 | (d[o + 3] & 0xFF);
    }

    static void require(byte[] d, int offset, int length, String what) {
        if (offset < 0 || length < 0 || offset + length > d.length) {
            throw new GsFormatException(what + " : octets " + offset + ".." + (offset + length)
                    + " hors fichier (taille " + d.length + ")");
        }
    }
}
