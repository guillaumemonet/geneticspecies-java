package fr.eloane.gs.engine.texture;

/** Texture : image, repetition et filtrage. */
public abstract class Texture {

    public enum WrapMode {
        Repeat, EdgeClamp, MirroredRepeat
    }

    public enum WrapAxis {
        S, T
    }

    public enum MinFilter {
        NearestNoMipMaps, BilinearNoMipMaps, NearestNearestMipMap, BilinearNearestMipMap, NearestLinearMipMap, Trilinear;

        public boolean usesMipMapLevels() {
            return this != NearestNoMipMaps && this != BilinearNoMipMaps;
        }
    }

    public enum MagFilter {
        Nearest, Bilinear
    }

    protected Image image;
    protected WrapMode wrapS = WrapMode.EdgeClamp;
    protected WrapMode wrapT = WrapMode.EdgeClamp;
    protected MinFilter minFilter = MinFilter.BilinearNoMipMaps;
    protected MagFilter magFilter = MagFilter.Bilinear;
    /** Objet du GPU, tenu par le rendu. */
    public int gpuId;
    public int gpuContext = -1;
    public int gpuVersion = -1;
    public int gpuSettings = -1;

    public Image getImage() {
        return image;
    }

    public void setImage(Image image) {
        this.image = image;
        gpuVersion = -1;
    }

    public void setWrap(WrapMode mode) {
        wrapS = mode;
        wrapT = mode;
    }

    public void setWrap(WrapAxis axis, WrapMode mode) {
        if (axis == WrapAxis.S) {
            wrapS = mode;
        } else {
            wrapT = mode;
        }
    }

    public WrapMode getWrap(WrapAxis axis) {
        return axis == WrapAxis.S ? wrapS : wrapT;
    }

    public void setMinFilter(MinFilter f) {
        minFilter = f;
    }

    public void setMagFilter(MagFilter f) {
        magFilter = f;
    }

    public MinFilter getMinFilter() {
        return minFilter;
    }

    public MagFilter getMagFilter() {
        return magFilter;
    }

    /** Reglages GPU sous forme d'un nombre, pour savoir s'ils ont change. */
    public int settingsKey() {
        return wrapS.ordinal() | wrapT.ordinal() << 2 | minFilter.ordinal() << 4 | magFilter.ordinal() << 8;
    }
}
