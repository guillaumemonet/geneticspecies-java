package fr.eloane.gs.engine.math;

/** Couleur RVBA en float, de 0 a 1. */
public final class ColorRGBA implements Cloneable {

    public static final ColorRGBA Black = new ColorRGBA(0, 0, 0, 1);
    public static final ColorRGBA White = new ColorRGBA(1, 1, 1, 1);
    public static final ColorRGBA DarkGray = new ColorRGBA(0.2f, 0.2f, 0.2f, 1);
    public static final ColorRGBA Gray = new ColorRGBA(0.5f, 0.5f, 0.5f, 1);
    public static final ColorRGBA LightGray = new ColorRGBA(0.8f, 0.8f, 0.8f, 1);
    public static final ColorRGBA Red = new ColorRGBA(1, 0, 0, 1);
    public static final ColorRGBA Green = new ColorRGBA(0, 1, 0, 1);
    public static final ColorRGBA Blue = new ColorRGBA(0, 0, 1, 1);
    public static final ColorRGBA Yellow = new ColorRGBA(1, 1, 0, 1);
    public static final ColorRGBA Orange = new ColorRGBA(251f / 255f, 130f / 255f, 0, 1);
    public static final ColorRGBA Cyan = new ColorRGBA(0, 1, 1, 1);
    public static final ColorRGBA Magenta = new ColorRGBA(1, 0, 1, 1);
    public static final ColorRGBA BlackNoAlpha = new ColorRGBA(0, 0, 0, 0);

    public float r;
    public float g;
    public float b;
    public float a;

    public ColorRGBA() {
        this(1, 1, 1, 1);
    }

    public ColorRGBA(float r, float g, float b, float a) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
    }

    public ColorRGBA(ColorRGBA c) {
        this(c.r, c.g, c.b, c.a);
    }

    public ColorRGBA set(float r, float g, float b, float a) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.a = a;
        return this;
    }

    public ColorRGBA set(ColorRGBA c) {
        return set(c.r, c.g, c.b, c.a);
    }

    public ColorRGBA mult(float k) {
        return new ColorRGBA(r * k, g * k, b * k, a * k);
    }

    public ColorRGBA multLocal(float k) {
        return set(r * k, g * k, b * k, a * k);
    }

    public ColorRGBA interpolateLocal(ColorRGBA to, float t) {
        return set((1 - t) * r + t * to.r, (1 - t) * g + t * to.g, (1 - t) * b + t * to.b, (1 - t) * a + t * to.a);
    }

    public ColorRGBA interpolateLocal(ColorRGBA from, ColorRGBA to, float t) {
        set(from);
        return interpolateLocal(to, t);
    }

    public float getRed() {
        return r;
    }

    public float getGreen() {
        return g;
    }

    public float getBlue() {
        return b;
    }

    public float getAlpha() {
        return a;
    }

    public void setAlpha(float a) {
        this.a = a;
    }

    @Override
    public ColorRGBA clone() {
        return new ColorRGBA(r, g, b, a);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ColorRGBA c && c.r == r && c.g == g && c.b == b && c.a == a;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(r) * 29791 + Float.hashCode(g) * 961 + Float.hashCode(b) * 31 + Float.hashCode(a);
    }

    @Override
    public String toString() {
        return "Color[" + r + ", " + g + ", " + b + ", " + a + "]";
    }
}
