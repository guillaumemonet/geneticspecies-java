package fr.eloane.gs.engine.texture;

/** Texture 2D. */
public class Texture2D extends Texture {

    public Texture2D() {
    }

    public Texture2D(Image image) {
        this.image = image;
    }

    /** Texture vide (cible de rendu). */
    public Texture2D(int width, int height, Image.Format format) {
        this.image = new Image(format, width, height, null);
    }
}
