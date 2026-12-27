package fr.eloane.gs.data;

/** Image 8 bits a palette, pixels ranges ligne par ligne. */
public record IndexedImage(int width, int height, byte[] pixels) {

    public IndexedImage {
        if (pixels.length != width * height) {
            throw new IllegalArgumentException(width + "x" + height + " mais " + pixels.length + " pixels");
        }
    }

    public int index(int x, int y) {
        return pixels[y * width + x] & 0xFF;
    }
}
