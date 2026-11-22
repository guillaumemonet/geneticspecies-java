package fov.gs.cli;

import fov.gs.data.FloorTextures;
import fov.gs.data.GsFile;
import fov.gs.data.GsFormatException;
import fov.gs.data.AlphaTables;
import fov.gs.data.ObjectFrames;
import fov.gs.data.IndexedImage;
import fov.gs.data.LevelMap;
import fov.gs.data.Palette;
import fov.gs.data.SampleBank;
import fov.gs.data.WallTextures;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

/**
 * Outils sur les donnees Genetic Species.
 *
 * <pre>
 * probe   &lt;dossier GeneticSpecies&gt;              liste les fichiers et leur en-tete
 * extract &lt;dossier GeneticSpecies&gt; &lt;sortie&gt;     palettes et textures murales en PNG
 * </pre>
 *
 * La sortie contient des donnees du jeu d'origine : elle reste sur la machine de
 * l'utilisateur et ne doit jamais etre versionnee ni redistribuee.
 */
public final class Main {

    private static final Pattern LEVEL_MAP = Pattern.compile("Level(\\d\\d)\\.Map", Pattern.CASE_INSENSITIVE);

    public static void main(String[] args) throws IOException {
        if (args.length >= 2 && args[0].equals("probe")) {
            probe(Path.of(args[1]));
        } else if (args.length >= 3 && args[0].equals("music")) {
            music(Path.of(args[1]), Path.of(args[2]));
        } else if (args.length >= 3 && args[0].equals("extract")) {
            extract(Path.of(args[1]), Path.of(args[2]));
        } else {
            System.err.println("""
                    Usage :
                      probe   <dossier GeneticSpecies>
                      extract <dossier GeneticSpecies> <dossier de sortie>""");
            System.exit(2);
        }
    }

    private static void probe(Path dir) throws IOException {
        for (Path p : list(dir)) {
            byte[] d = Files.readAllBytes(p);
            String kind;
            if (GsFile.isGsFile(d)) {
                GsFile f = GsFile.parse(d, p.toString());
                kind = String.format(Locale.ROOT, "%-18s table %4d  en-tete %s  donnees %s", "\"" + f.name() + "\"",
                        f.tableEntries(), f.headerChecksumOk() ? "ok" : "KO",
                        f.payloadChecksumOk() ? "ok" : (f.hasTable() ? "KO" : "non verifiee"));
            } else {
                kind = describe(d);
            }
            System.out.printf(Locale.ROOT, "%-22s %10d  %s%n", p.getFileName(), d.length, kind);
        }
    }

    private static String describe(byte[] d) {
        if (d.length >= 4 && d[0] == 0 && d[1] == 0 && d[2] == 3 && (d[3] & 0xFF) == 0xF3) {
            return "executable AmigaOS (hunk)";
        }
        return "format inconnu";
    }

    private static void extract(Path dir, Path out) throws IOException {
        int levels = 0;
        int textures = 0;
        for (Path mapPath : list(dir)) {
            Matcher m = LEVEL_MAP.matcher(mapPath.getFileName().toString());
            if (!m.matches()) {
                continue;
            }
            String level = "Level" + m.group(1);
            byte[] raw = Files.readAllBytes(mapPath);
            if (!GsFile.isGsFile(raw)) {
                System.out.println(level + " : Map sans en-tete Genetic_Species, ignore");
                continue;
            }
            LevelMap map = new LevelMap(GsFile.parse(raw, mapPath.toString()));
            Palette pal = map.palette();
            Path levelOut = out.resolve(level);
            Files.createDirectories(levelOut);
            write(paletteSwatch(), pal, levelOut.resolve("palette.png"));
            StringBuilder borrowed = new StringBuilder();
            for (LevelMap.Borrowed b : LevelMap.Borrowed.values()) {
                String from = map.borrowedLevel(b);
                if (!from.equals(m.group(1))) {
                    borrowed.append(' ').append(b.name().toLowerCase(Locale.ROOT)).append('=').append(from);
                }
            }
            if (!borrowed.isEmpty()) {
                System.out.printf(Locale.ROOT, "%s : emprunte%s%n", level, borrowed);
            }

            Path wallsPath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.WALLS) + ".Walls");
            WallTextures walls = null;
            if (Files.exists(wallsPath)) {
                walls = new WallTextures(GsFile.read(wallsPath));
                Path wallOut = levelOut.resolve("walls");
                Files.createDirectories(wallOut);
                List<IndexedImage> all = new ArrayList<>();
                for (int t : walls.present()) {
                    IndexedImage img = walls.texture(t);
                    write(img, pal, wallOut.resolve(String.format(Locale.ROOT, "wall%02d.png", t)));
                    all.add(img);
                }
                write(sheet(all, 8), pal, levelOut.resolve("walls-sheet.png"));
                textures += all.size();
                System.out.printf(Locale.ROOT, "%s : palette, %d textures murales%n", level, all.size());
            } else {
                System.out.printf(Locale.ROOT, "%s : palette (pas de fichier Walls)%n", level);
            }

            writePlan(map, walls, pal, levelOut);

            Path floorsPath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.FLOORS) + ".Floors");
            if (Files.exists(floorsPath)) {
                FloorTextures floors = new FloorTextures(GsFile.read(floorsPath));
                Path floorOut = levelOut.resolve("floors");
                Files.createDirectories(floorOut);
                List<IndexedImage> fl = floors.floorVariants();
                List<IndexedImage> ce = floors.ceilingVariants();
                for (int i = 0; i < fl.size(); i++) {
                    write(fl.get(i), pal, floorOut.resolve(String.format(Locale.ROOT, "sol%d.png", i)));
                }
                for (int i = 0; i < ce.size(); i++) {
                    write(ce.get(i), pal, floorOut.resolve(String.format(Locale.ROOT, "plafond%d.png", i)));
                }
                List<IndexedImage> all = floors.allBlocks();
                write(sheet(all, 4), pal, levelOut.resolve("floors-sheet.png"));
                System.out.printf(Locale.ROOT, "%s : sol %d image(s), plafond %d image(s), %d blocs%n", level,
                        fl.size(), ce.size(), all.size());
            }

            // images melangees au decor (explosions, halos) : couleur et opacite tirees de la
            // table LevelNN.Alpha que designe l'octet d'en-tete de l'image, comme dans le moteur
            Path alphaPath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.ALPHA) + ".Alpha");
            AlphaTables alpha = Files.exists(alphaPath) ? new AlphaTables(GsFile.read(alphaPath)) : null;
            Path objectsPath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.OBJECTS) + ".Objects");
            if (Files.exists(objectsPath)) {
                extractSprites(new ObjectFrames(GsFile.read(objectsPath)), pal, alpha, levelOut, "objects", level);
            }
            Path explodePath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.EXPLODE) + ".Explode");
            if (Files.exists(explodePath)) {
                extractSprites(new ObjectFrames(GsFile.read(explodePath)), pal, alpha, levelOut, "explode", level);
            }

            Path samplesPath = dir.resolve("Level" + map.borrowedLevel(LevelMap.Borrowed.SAMPLES) + ".Samples");
            if (Files.exists(samplesPath)) {
                SampleBank bank = new SampleBank(GsFile.read(samplesPath));
                Path soundOut = levelOut.resolve("sounds");
                Files.createDirectories(soundOut);
                int n = 0;
                int aliases = 0;
                StringBuilder index = new StringBuilder("son  frequence  volume  priorite  boucle  echantillons\n");
                for (int s = 0; s < SampleBank.SOUNDS; s++) {
                    if (!bank.exists(s)) {
                        continue;
                    }
                    SampleBank.Sound info = bank.info(s);
                    index.append(String.format(Locale.ROOT, "%3d  %6d Hz  0x%04x  %8d  %6s  %d%s%n", s, info.frequency(),
                            info.volume(), info.priority(), info.loops() ? String.valueOf(info.loopSound()) : "-",
                            info.length(), bank.canonical(s) != s ? "  = son " + bank.canonical(s) : ""));
                    if (bank.canonical(s) != s) {
                        aliases++;
                        continue;
                    }
                    Wav.write8(soundOut.resolve(String.format(Locale.ROOT, "sound%03d.wav", s)), bank.pcm(s),
                            info.frequency());
                    n++;
                }
                Files.writeString(levelOut.resolve("sounds.txt"), index);
                System.out.printf(Locale.ROOT, "%s : %d sons (%d numeros en double)%n", level, n, aliases);
            }
            levels++;
        }
        System.out.printf(Locale.ROOT, "%d niveaux, %d textures -> %s%n", levels, textures, out.toAbsolutePath());
    }

    private static List<Path> list(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile).sorted().toList();
        }
    }

    /** 16 x 16 cases de 8 pixels, une par index. */
    private static IndexedImage paletteSwatch() {
        int cell = 8;
        int w = 16 * cell;
        byte[] px = new byte[w * w];
        for (int y = 0; y < w; y++) {
            for (int x = 0; x < w; x++) {
                px[y * w + x] = (byte) ((y / cell) * 16 + x / cell);
            }
        }
        return new IndexedImage(w, w, px);
    }

    /** Planche contact : images cote a cote separees de 2 pixels a l'index 0. */
    private static IndexedImage sheet(List<IndexedImage> images, int columns) {
        if (images.isEmpty()) {
            return new IndexedImage(1, 1, new byte[1]);
        }
        int cw = images.get(0).width() + 2;
        int ch = images.get(0).height() + 2;
        int cols = Math.min(columns, images.size());
        int rows = (images.size() + cols - 1) / cols;
        int w = cols * cw;
        byte[] px = new byte[w * rows * ch];
        for (int i = 0; i < images.size(); i++) {
            IndexedImage img = images.get(i);
            int ox = (i % cols) * cw;
            int oy = (i / cols) * ch;
            for (int y = 0; y < img.height(); y++) {
                System.arraycopy(img.pixels(), y * img.width(), px, (oy + y) * w + ox, img.width());
            }
        }
        return new IndexedImage(w, rows * ch, px);
    }

    /**
     * Plan vu de dessus, 4 pixels par cellule : murs a la couleur moyenne de leur bande de
     * texture, roche en gris, cases bloquees en bleu sombre, objets en points (jaune :
     * objet ordinaire, magenta : type 0x0Dxx). Ecrit aussi la liste des objets.
     */
    private static void writePlan(LevelMap map, WallTextures walls, Palette pal, Path levelOut) throws IOException {
        int[] stripColor = new int[WallTextures.STRIPS];
        if (walls != null) {
            for (int t : walls.present()) {
                IndexedImage img = walls.texture(t);
                for (int s = 0; s < WallTextures.STRIPS_PER_TEXTURE; s++) {
                    // la bande s occupe les colonnes 128 - 32 (s + 1) .. 128 - 32 s (stockage inverse)
                    long r = 0;
                    long g = 0;
                    long b = 0;
                    int x0 = WallTextures.SIZE - WallTextures.STRIP_COLUMNS * (s + 1);
                    for (int y = 0; y < WallTextures.SIZE; y++) {
                        for (int x = x0; x < x0 + WallTextures.STRIP_COLUMNS; x++) {
                            int c = pal.rgb(img.index(x, y));
                            r += c >> 16 & 0xFF;
                            g += c >> 8 & 0xFF;
                            b += c & 0xFF;
                        }
                    }
                    int n = WallTextures.SIZE * WallTextures.STRIP_COLUMNS;
                    // eclairci pour rester lisible sur le plan
                    int rr = (int) Math.min(255, 60 + r / n * 3 / 2);
                    int gg = (int) Math.min(255, 60 + g / n * 3 / 2);
                    int bb = (int) Math.min(255, 60 + b / n * 3 / 2);
                    stripColor[t * WallTextures.STRIPS_PER_TEXTURE + s] = rr << 16 | gg << 8 | bb;
                }
            }
        }
        int scale = 4;
        BufferedImage bi = new BufferedImage(LevelMap.WIDTH * scale, LevelMap.HEIGHT * scale, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < LevelMap.HEIGHT; y++) {
            for (int x = 0; x < LevelMap.WIDTH; x++) {
                int cell = map.wallCell(x, y);
                int c;
                if (map.isVisibleWall(x, y)) {
                    c = stripColor[LevelMap.wallStrip(cell)];
                    if (c == 0) {
                        c = 0xFF00FF; // bande absente : a signaler
                    }
                } else if (LevelMap.isSolid(cell)) {
                    c = 0x3A3A3A;
                } else if (LevelMap.isBlocked(cell)) {
                    c = 0x101830;
                } else {
                    c = 0x000000;
                }
                for (int dy = 0; dy < scale; dy++) {
                    for (int dx = 0; dx < scale; dx++) {
                        bi.setRGB(x * scale + dx, y * scale + dy, c);
                    }
                }
            }
        }
        StringBuilder txt = new StringBuilder("rangee colonne type   parametres\n");
        for (LevelMap.Placement p : map.placements()) {
            int c = (p.type() >> 8) == 0x0D ? 0xFF40FF : 0xFFE040;
            for (int dy = 1; dy < scale - 1; dy++) {
                for (int dx = 1; dx < scale - 1; dx++) {
                    bi.setRGB(p.column() * scale + dx, p.row() * scale + dy, c);
                }
            }
            txt.append(String.format(Locale.ROOT, "%6d %7d 0x%04x %s%n", p.row(), p.column(), p.type(),
                    p.params() == -1 ? "" : String.format(Locale.ROOT, "%08x", p.params())));
        }
        Files.writeString(levelOut.resolve("placements.txt"), txt);
        if (!ImageIO.write(bi, "png", levelOut.resolve("plan.png").toFile())) {
            throw new IOException("Pas d'encodeur PNG");
        }
    }

    /**
     * Musique de la sequence de fin (module TP3 a la fin de LevelFE.Objects) rendue en WAV
     * 44,1 kHz stereo, une fois la chanson, pour l'ecouter.
     */
    private static void music(Path dir, Path wav) throws IOException {
        Path fe = fov.gs.data.Outro.locate(dir);
        if (fe == null) {
            throw new IOException("LevelFE.Objects introuvable dans " + dir);
        }
        fov.gs.data.Tp3Module m = fov.gs.data.Tp3Module.parse(fov.gs.data.Outro.read(fe).music());
        int rate = 44100;
        fov.gs.data.Tp3Player player = new fov.gs.data.Tp3Player(m, rate);
        java.io.ByteArrayOutputStream acc = new java.io.ByteArrayOutputStream();
        short[] buf = new short[2 * rate];
        java.util.List<short[]> parts = new ArrayList<>();
        int seconds = 0;
        while (!player.looped() && seconds < 900) {
            player.render(buf, rate);
            parts.add(buf.clone());
            seconds++;
        }
        short[] all = new short[parts.size() * buf.length];
        for (int i = 0; i < parts.size(); i++) {
            System.arraycopy(parts.get(i), 0, all, i * buf.length, buf.length);
        }
        acc.close();
        if (wav.getParent() != null) {
            Files.createDirectories(wav.getParent());
        }
        Wav.write16Stereo(wav, all, rate);
        System.out.printf(Locale.ROOT, "\"%s\" : %d instruments, %d positions, %d s -> %s%n", m.title(),
                m.instruments().size(), m.length(), seconds, wav);
    }

    /** Images d'un fichier de sprites (Objects ou Explode) : une PNG par image et une planche. */
    private static void extractSprites(ObjectFrames sprites, Palette pal, AlphaTables alpha, Path levelOut,
            String kind, String level) throws IOException {
        Path out = levelOut.resolve(kind);
        Files.createDirectories(out);
        List<ObjectFrames.Frame> frames = new ArrayList<>();
        int rejected = 0;
        for (int i = 0; i < sprites.entries(); i++) {
            if (!sprites.visible(i)) {
                continue;
            }
            try {
                ObjectFrames.Frame f = sprites.frame(i);
                writeArgb(List.of(f), 1, pal, alpha, out.resolve(String.format(Locale.ROOT, "frame%03x.png", i)));
                frames.add(f);
            } catch (GsFormatException e) {
                rejected++;
            }
        }
        writeArgb(frames, 16, pal, alpha, levelOut.resolve(kind + "-sheet.png"));
        System.out.printf(Locale.ROOT, "%s : %d images (%s)%s%n", level, frames.size(), kind,
                rejected > 0 ? " (" + rejected + " entrees illisibles)" : "");
    }

    /**
     * PNG RGBA d'une ou plusieurs images de sprites, en grille ; les pixels transparents
     * le restent, le fond des cases d'une planche est gris fonce. Une image melangee au
     * decor (octet de table non nul) prend la couleur et l'opacite equivalentes a sa table.
     */
    private static void writeArgb(List<ObjectFrames.Frame> frames, int columns, Palette pal, AlphaTables alpha,
            Path file) throws IOException {
        if (frames.isEmpty()) {
            return;
        }
        int cw = 0;
        int ch = 0;
        for (ObjectFrames.Frame f : frames) {
            cw = Math.max(cw, f.image().width());
            ch = Math.max(ch, f.image().height());
        }
        boolean single = frames.size() == 1;
        int pad = single ? 0 : 2;
        cw += pad;
        ch += pad;
        int cols = Math.min(columns, frames.size());
        int rows = (frames.size() + cols - 1) / cols;
        BufferedImage bi = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_ARGB);
        if (!single) {
            for (int y = 0; y < bi.getHeight(); y++) {
                for (int x = 0; x < bi.getWidth(); x++) {
                    bi.setRGB(x, y, 0xFF202020);
                }
            }
        }
        for (int i = 0; i < frames.size(); i++) {
            IndexedImage img = frames.get(i).image();
            boolean[] opaque = frames.get(i).opaque();
            int table = frames.get(i).flags() & 0xFF;
            boolean blended = table != 0 && alpha != null && alpha.exists(table);
            AlphaTables.Blend[] cache = new AlphaTables.Blend[256];
            // ancrage en bas de la case : les sprites reposent sur le sol
            int ox = (i % cols) * cw + (cw - pad - img.width()) / 2;
            int oy = (i / cols) * ch + (ch - pad - img.height());
            for (int y = 0; y < img.height(); y++) {
                for (int x = 0; x < img.width(); x++) {
                    if (!opaque[y * img.width() + x]) {
                        continue;
                    }
                    int s = img.index(x, y);
                    if (blended) {
                        if (cache[s] == null) {
                            cache[s] = alpha.fit(table, s, pal);
                        }
                        // sur une planche, composer (prémultiplié) sur le fond gris
                        bi.setRGB(ox + x, oy + y, single ? cache[s].straightArgb()
                                : over(cache[s], bi.getRGB(ox + x, oy + y)));
                    } else {
                        bi.setRGB(ox + x, oy + y, 0xFF000000 | pal.rgb(s));
                    }
                }
            }
        }
        if (!ImageIO.write(bi, "png", file.toFile())) {
            throw new IOException("Pas d'encodeur PNG pour " + file);
        }
    }

    private static int over(AlphaTables.Blend b, int below) {
        int out = 0xFF000000;
        for (int sh = 0; sh <= 16; sh += 8) {
            int c = (b.premultiplied() >> sh & 0xFF) + (below >> sh & 0xFF) * (255 - b.alpha()) / 255;
            out |= Math.min(255, c) << sh;
        }
        return out;
    }

    /** PNG a palette : les index d'origine sont conserves tels quels. */
    private static void write(IndexedImage img, Palette pal, Path file) throws IOException {
        byte[] r = new byte[256];
        byte[] g = new byte[256];
        byte[] b = new byte[256];
        for (int i = 0; i < 256; i++) {
            int c = pal.rgb(i);
            r[i] = (byte) (c >> 16);
            g[i] = (byte) (c >> 8);
            b[i] = (byte) c;
        }
        IndexColorModel cm = new IndexColorModel(8, 256, r, g, b);
        BufferedImage bi = new BufferedImage(img.width(), img.height(), BufferedImage.TYPE_BYTE_INDEXED, cm);
        bi.getRaster().setDataElements(0, 0, img.width(), img.height(), img.pixels());
        if (!ImageIO.write(bi, "png", file.toFile())) {
            throw new IOException("Pas d'encodeur PNG pour " + file);
        }
    }
}
