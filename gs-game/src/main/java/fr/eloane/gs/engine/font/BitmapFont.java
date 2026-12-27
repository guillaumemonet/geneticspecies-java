package fr.eloane.gs.engine.font;

/** Police des textes de mise au point : la petite police du kit (3 x 5), agrandie. */
public final class BitmapFont {

    /** Taille d'un pixel de la police, en pixels de l'ecran virtuel. */
    private final int scale;

    public BitmapFont(int scale) {
        this.scale = scale;
    }

    public int scale() {
        return scale;
    }

    public float getLineHeight() {
        return 7f * scale;
    }
}
