package fr.eloane.gs.engine.material;

/** Etat du trace d'un materiau : melange, profondeur, faces cachees. */
public final class RenderState implements Cloneable {

    public enum BlendMode {
        Off, Additive, PremultAlpha, AlphaAdditive, Color, Alpha, Modulate, ModulateX2, Screen
    }

    public enum FaceCullMode {
        Off, Front, Back, FrontAndBack
    }

    private BlendMode blendMode = BlendMode.Off;
    private FaceCullMode faceCullMode = FaceCullMode.Back;
    private boolean depthWrite = true;
    private boolean depthTest = true;
    private boolean colorWrite = true;

    public BlendMode getBlendMode() {
        return blendMode;
    }

    public void setBlendMode(BlendMode b) {
        blendMode = b;
    }

    public FaceCullMode getFaceCullMode() {
        return faceCullMode;
    }

    public void setFaceCullMode(FaceCullMode f) {
        faceCullMode = f;
    }

    public boolean isDepthWrite() {
        return depthWrite;
    }

    public void setDepthWrite(boolean on) {
        depthWrite = on;
    }

    public boolean isDepthTest() {
        return depthTest;
    }

    public void setDepthTest(boolean on) {
        depthTest = on;
    }

    public boolean isColorWrite() {
        return colorWrite;
    }

    public void setColorWrite(boolean on) {
        colorWrite = on;
    }

    @Override
    public RenderState clone() {
        try {
            return (RenderState) super.clone();
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
}
