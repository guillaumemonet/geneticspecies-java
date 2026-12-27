package fr.eloane.gs.engine.math;

import java.util.Random;

/** Fonctions et constantes en float (noms de jME). */
public final class FastMath {

    public static final float PI = (float) Math.PI;
    public static final float TWO_PI = 2f * PI;
    public static final float HALF_PI = 0.5f * PI;
    public static final float QUARTER_PI = 0.25f * PI;
    public static final float INV_PI = 1f / PI;
    public static final float DEG_TO_RAD = PI / 180f;
    public static final float RAD_TO_DEG = 180f / PI;
    public static final float ZERO_TOLERANCE = 0.0001f;
    public static final float FLT_EPSILON = 1.1920928955078125E-7f;
    public static final Random rand = new Random();

    private FastMath() {
    }

    public static float sin(float a) {
        return (float) Math.sin(a);
    }

    public static float cos(float a) {
        return (float) Math.cos(a);
    }

    public static float tan(float a) {
        return (float) Math.tan(a);
    }

    public static float atan2(float y, float x) {
        return (float) Math.atan2(y, x);
    }

    public static float atan(float v) {
        return (float) Math.atan(v);
    }

    public static float asin(float v) {
        return v >= 1 ? HALF_PI : v <= -1 ? -HALF_PI : (float) Math.asin(v);
    }

    public static float acos(float v) {
        return v >= 1 ? 0 : v <= -1 ? PI : (float) Math.acos(v);
    }

    public static float sqrt(float v) {
        return (float) Math.sqrt(v);
    }

    public static float invSqrt(float v) {
        return (float) (1.0 / Math.sqrt(v));
    }

    public static float abs(float v) {
        return Math.abs(v);
    }

    public static float sqr(float v) {
        return v * v;
    }

    public static float floor(float v) {
        return (float) Math.floor(v);
    }

    public static float ceil(float v) {
        return (float) Math.ceil(v);
    }

    public static float pow(float a, float b) {
        return (float) Math.pow(a, b);
    }

    public static float exp(float v) {
        return (float) Math.exp(v);
    }

    public static float sign(float v) {
        return Math.signum(v);
    }

    public static float clamp(float v, float min, float max) {
        return v < min ? min : v > max ? max : v;
    }

    public static float saturate(float v) {
        return clamp(v, 0f, 1f);
    }

    public static float interpolateLinear(float t, float a, float b) {
        return (1f - t) * a + t * b;
    }

    public static float nextRandomFloat() {
        return rand.nextFloat();
    }

    public static int nextRandomInt(int min, int max) {
        return (int) (nextRandomFloat() * (max - min + 1)) + min;
    }

    public static float normalize(float val, float min, float max) {
        float range = max - min;
        while (val > max) {
            val -= range;
        }
        while (val < min) {
            val += range;
        }
        return val;
    }
}
