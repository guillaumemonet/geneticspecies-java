package fov.gs.cli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ecriture de fichiers WAV PCM. */
final class Wav {

    private Wav() {
    }

    /** @param signedPcm echantillons signes (format Amiga), convertis en non signes pour le WAV */
    static void write8(Path file, byte[] signedPcm, int rate) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + signedPcm.length + 1);
        int pad = signedPcm.length & 1;
        out.writeBytes("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, 36 + signedPcm.length + pad);
        out.writeBytes("WAVEfmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, 16);
        le16(out, 1);       // PCM
        le16(out, 1);       // mono
        le32(out, rate);
        le32(out, rate);    // octets par seconde
        le16(out, 1);       // alignement
        le16(out, 8);       // bits
        out.writeBytes("data".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, signedPcm.length);
        for (byte b : signedPcm) {
            out.write((b + 128) & 0xFF);
        }
        if (pad != 0) {
            out.write(0x80);
        }
        Files.write(file, out.toByteArray());
    }

    /** WAV PCM 16 bits stereo, echantillons entrelaces (gauche, droite). */
    static void write16Stereo(Path file, short[] pcm, int rate) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + 2 * pcm.length);
        out.writeBytes("RIFF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, 36 + 2 * pcm.length);
        out.writeBytes("WAVEfmt ".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, 16);
        le16(out, 1);
        le16(out, 2);
        le32(out, rate);
        le32(out, rate * 4);
        le16(out, 4);
        le16(out, 16);
        out.writeBytes("data".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        le32(out, 2 * pcm.length);
        for (short v : pcm) {
            le16(out, v);
        }
        Files.write(file, out.toByteArray());
    }

    private static void le16(ByteArrayOutputStream o, int v) {
        o.write(v);
        o.write(v >>> 8);
    }

    private static void le32(ByteArrayOutputStream o, int v) {
        le16(o, v);
        le16(o, v >>> 16);
    }
}
