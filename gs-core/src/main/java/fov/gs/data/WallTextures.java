package fov.gs.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fichier {@code LevelNN.Walls} : textures murales 128 x 128 en 8 bits.
 *
 * <p>Table de 258 pointeurs (voir {@link GsFile}) : les 256 premiers designent des
 * bandes de 4096 octets (0 = bande inutilisee), puis :
 * <pre>
 *  [256] 64 WORD, un par texture : FFFF = rien ; 08xx = la texture bascule vers xx
 *        (interrupteurs : « DOOR SEAL » 0x17 -> 0x16, « LASER GRID » au niveau 01)
 *  [257] murs animes : groupes [WORD bande de depart][LONG bandes...][LONG &lt; 0], fin par
 *        un WORD &lt; 0 ; le jeu remplace les numeros par les adresses des bandes ($5E5B8).
 *        Les bandes vont par 4 : chaque groupe de 4 est une image (ventilateurs du niveau
 *        01 : bandes 124-155 = 8 textures ; au niveau 38 chaque image est repetee 3 fois)
 * </pre>
 *
 * <p>Une bande contient 32 colonnes de 128 pixels, rangees colonne par colonne comme le
 * veut un moteur a lancer de rayons. Les bandes {@code 4t .. 4t+3} forment la texture
 * {@code t} : 64 textures au plus. Les colonnes sont stockees de droite a gauche ; on les
 * remet dans le sens de lecture (« DOOR SEAL » devient lisible).
 */
public final class WallTextures {

    public static final int STRIPS = 256;
    public static final int STRIPS_PER_TEXTURE = 4;
    public static final int MAX_TEXTURES = STRIPS / STRIPS_PER_TEXTURE;
    public static final int SIZE = 128;
    public static final int STRIP_COLUMNS = SIZE / STRIPS_PER_TEXTURE;
    public static final int STRIP_BYTES = STRIP_COLUMNS * SIZE;

    /** Mur anime : la texture {@code texture} affiche tour a tour les textures {@code frames}. */
    public record Animation(int texture, List<Integer> frames) {
    }

    private final GsFile file;
    private final byte[] data;
    private final int[] stripOffsets = new int[STRIPS];
    private final String origin;

    public WallTextures(GsFile file) {
        this.file = file;
        this.data = file.payload();
        this.origin = file.name();
        if (file.tableEntries() < STRIPS) {
            throw new GsFormatException(origin + " : " + file.tableEntries() + " entrees, " + STRIPS + " attendues");
        }
        for (int i = 0; i < STRIPS; i++) {
            // Les bandes inutilisees valent 0, pas FFFFFFFF : relogees, elles viseraient la
            // premiere table annexe (entree 256), jamais une bande.
            int o = file.rawEntry(i) == 0 ? -1 : file.pointer(i);
            if (o != -1) {
                Bytes.require(data, o, STRIP_BYTES, origin + " bande " + i);
            }
            stripOffsets[i] = o;
        }
    }

    /** Murs animes (entree 257) ; liste vide si le fichier n'en a pas. */
    public List<Animation> animations() {
        List<Animation> out = new ArrayList<>();
        if (file.tableEntries() <= 257 || file.pointer(257) == -1) {
            return out;
        }
        int o = file.pointer(257);
        while (true) {
            Bytes.require(data, o, 2, origin + " murs animes");
            int start = (short) Bytes.u16(data, o);
            o += 2;
            if (start < 0) {
                break;
            }
            List<Integer> strips = new ArrayList<>();
            while (true) {
                Bytes.require(data, o, 4, origin + " murs animes");
                int s = Bytes.s32(data, o);
                o += 4;
                if (s < 0) {
                    break;
                }
                strips.add(s);
            }
            if (start % STRIPS_PER_TEXTURE != 0 || strips.size() % STRIPS_PER_TEXTURE != 0) {
                throw new GsFormatException(origin + " : mur anime non aligne sur 4 bandes (" + start + ")");
            }
            List<Integer> frames = new ArrayList<>();
            for (int i = 0; i < strips.size(); i += STRIPS_PER_TEXTURE) {
                int first = strips.get(i);
                for (int k = 1; k < STRIPS_PER_TEXTURE; k++) {
                    if (strips.get(i + k) != first + k || first % STRIPS_PER_TEXTURE != 0) {
                        throw new GsFormatException(origin + " : image de mur anime non contigue");
                    }
                }
                frames.add(first / STRIPS_PER_TEXTURE);
            }
            out.add(new Animation(start / STRIPS_PER_TEXTURE, Collections.unmodifiableList(frames)));
        }
        return out;
    }

    /**
     * Texture vers laquelle bascule la texture {@code t} quand on l'active (interrupteur),
     * ou -1 (entree 256 : WORD 08xx).
     */
    public int switchTarget(int t) {
        if (file.tableEntries() <= 256 || file.pointer(256) == -1) {
            return -1;
        }
        int o = file.pointer(256) + 2 * t;
        Bytes.require(data, o, 2, origin + " interrupteurs");
        int w = Bytes.u16(data, o);
        return (w >> 8) == 0x08 ? (w & 0xFF) : -1;
    }

    /**
     * Mot d'attribut de la texture (entree 256), teste par le jeu quand on actionne le mur
     * ($52B8A) : bit 8 ecran d'ascenseur, bit 9 terminal (menu du jeu), bit 10 terminal a mot
     * de passe, bit 11 interrupteur (octet bas : texture cible), bit 12 autre ; 0 sinon.
     */
    public int attribute(int t) {
        if (file.tableEntries() <= 256 || file.pointer(256) == -1 || t < 0 || t >= MAX_TEXTURES) {
            return 0;
        }
        int o = file.pointer(256) + 2 * t;
        int w = o + 2 <= data.length ? Bytes.u16(data, o) : 0;
        return w == 0xFFFF ? 0 : w;                    // FFFF : texture sans fonction
    }

    /** Vrai si au moins une des quatre bandes de la texture existe. */
    public boolean exists(int texture) {
        for (int s = 0; s < STRIPS_PER_TEXTURE; s++) {
            if (stripOffsets[texture * STRIPS_PER_TEXTURE + s] != -1) {
                return true;
            }
        }
        return false;
    }

    /** Numeros des textures presentes, dans l'ordre. */
    public List<Integer> present() {
        List<Integer> out = new ArrayList<>();
        for (int t = 0; t < MAX_TEXTURES; t++) {
            if (exists(t)) {
                out.add(t);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** Texture remise a l'endroit, lignes de haut en bas ; une bande absente reste a l'index 0. */
    public IndexedImage texture(int texture) {
        if (texture < 0 || texture >= MAX_TEXTURES) {
            throw new IndexOutOfBoundsException(origin + " : texture " + texture);
        }
        byte[] px = new byte[SIZE * SIZE];
        for (int s = 0; s < STRIPS_PER_TEXTURE; s++) {
            int o = stripOffsets[texture * STRIPS_PER_TEXTURE + s];
            if (o == -1) {
                continue;
            }
            for (int c = 0; c < STRIP_COLUMNS; c++) {
                int x = SIZE - 1 - (s * STRIP_COLUMNS + c);
                int col = o + c * SIZE;
                for (int y = 0; y < SIZE; y++) {
                    px[y * SIZE + x] = data[col + y];
                }
            }
        }
        return new IndexedImage(SIZE, SIZE, px);
    }
}
