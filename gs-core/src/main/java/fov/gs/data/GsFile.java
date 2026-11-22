package fov.gs.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Conteneur commun aux fichiers de niveau ({@code LevelNN.Map}, {@code .Walls},
 * {@code .Floors}, {@code .Objects}, {@code .Samples}, {@code .Alpha}, {@code .Explode})
 * et a quelques autres ({@code StageNN.<langue>}, {@code WinsizNNN}, {@code Viewer*.Pictures}).
 *
 * <pre>
 *  0  16 octets  "Genetic_Species."
 * 16  16 octets  nom en ASCII complete par des espaces, ex. "Level01 Walls   "
 * 32  WORD       bit 15 : la charge utile commence par une table de pointeurs ;
 *                bits 0-14 : nombre d'entrees de cette table
 * 34  LONG       somme de controle de l'en-tete (8 LONG + le WORD precedent)
 * 38  LONG       somme de controle de la charge utile (LONG puis octets restants)
 * 42  ...        charge utile, non compressee, entiers gros-boutistes (68000)
 * </pre>
 *
 * Le chargeur du jeu (routine a $560C8 de l'executable) verifie les deux sommes, puis
 * ajoute a chaque entree de la table l'adresse de la fin de la table ; FFFFFFFF reste
 * un pointeur nul. Tous les decalages de la table sont donc relatifs a
 * {@link #dataBase()}, et non au debut de la charge utile.
 */
public final class GsFile {

    public static final int HEADER_SIZE = 42;
    private static final byte[] MAGIC = "Genetic_Species.".getBytes(StandardCharsets.US_ASCII);

    private final String name;
    private final int flags;
    private final int headerChecksum;
    private final int payloadChecksum;
    private final boolean headerOk;
    private final byte[] payload;

    private GsFile(String name, int flags, int headerChecksum, int payloadChecksum, boolean headerOk, byte[] payload) {
        this.name = name;
        this.flags = flags;
        this.headerChecksum = headerChecksum;
        this.payloadChecksum = payloadChecksum;
        this.headerOk = headerOk;
        this.payload = payload;
    }

    public static GsFile read(Path path) throws IOException {
        return parse(Files.readAllBytes(path), path.getFileName().toString());
    }

    /** @param origin nom du fichier, pour les messages d'erreur */
    public static GsFile parse(byte[] data, String origin) {
        if (!isGsFile(data)) {
            throw new GsFormatException(origin + " : en-tete \"Genetic_Species.\" absent");
        }
        String name = new String(data, 16, 16, StandardCharsets.US_ASCII).strip();
        int flags = Bytes.u16(data, 32);
        int sum = 0;
        for (int i = 0; i < 32; i += 4) {
            sum += Bytes.s32(data, i);
        }
        // add.w : seul le mot de poids faible recoit l'addition, sans retenue
        sum = (sum & 0xFFFF0000) | ((sum + flags) & 0xFFFF);
        int headerChecksum = Bytes.s32(data, 34);
        byte[] payload = Arrays.copyOfRange(data, HEADER_SIZE, data.length);
        GsFile f = new GsFile(name, flags, headerChecksum, Bytes.s32(data, 38), sum == headerChecksum, payload);
        Bytes.require(payload, 0, f.tableEntries() * 4, origin + " : table de pointeurs");
        return f;
    }

    public static boolean isGsFile(byte[] data) {
        return data.length >= HEADER_SIZE && Arrays.equals(data, 0, MAGIC.length, MAGIC, 0, MAGIC.length);
    }

    /** Nom inscrit dans l'en-tete, sans les espaces de fin : "Level01 Walls". */
    public String name() {
        return name;
    }

    /** Vrai si la charge utile commence par une table de pointeurs. */
    public boolean hasTable() {
        return (flags & 0x8000) != 0;
    }

    public int tableEntries() {
        return flags & 0x7FFF;
    }

    /** Debut des donnees : la fin de la table, origine de tous ses pointeurs. */
    public int dataBase() {
        return tableEntries() * 4;
    }

    /** Entree {@code i} de la table convertie en decalage dans la charge utile, -1 si nulle. */
    public int pointer(int i) {
        if (i < 0 || i >= tableEntries()) {
            throw new IndexOutOfBoundsException(name + " : entree " + i + " sur " + tableEntries());
        }
        int raw = Bytes.s32(payload, 4 * i);
        return raw == -1 ? -1 : dataBase() + raw;
    }

    /** Valeur brute de l'entree {@code i}, avant relocation. */
    public int rawEntry(int i) {
        if (i < 0 || i >= tableEntries()) {
            throw new IndexOutOfBoundsException(name + " : entree " + i + " sur " + tableEntries());
        }
        return Bytes.s32(payload, 4 * i);
    }

    /** Somme de controle de l'en-tete conforme a celle que verifie le jeu. */
    public boolean headerChecksumOk() {
        return headerOk;
    }

    /** Somme de controle de la charge utile conforme ; le jeu ne la verifie que si {@link #hasTable()}. */
    public boolean payloadChecksumOk() {
        int sum = 0;
        int n = payload.length & ~3;
        for (int i = 0; i < n; i += 4) {
            sum += Bytes.s32(payload, i);
        }
        for (int i = n; i < payload.length; i++) {
            // add.b : seul l'octet de poids faible recoit l'addition, sans retenue
            sum = (sum & 0xFFFFFF00) | ((sum + (payload[i] & 0xFF)) & 0xFF);
        }
        return sum == payloadChecksum;
    }

    /** La charge utile ; le tableau est partage, ne pas le modifier. */
    public byte[] payload() {
        return payload;
    }
}
