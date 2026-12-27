package fr.eloane.gs.engine.scene.control;

import fr.eloane.gs.engine.renderer.RenderManager;
import fr.eloane.gs.engine.renderer.ViewPort;
import fr.eloane.gs.engine.scene.Spatial;

/** Controle avec un etat actif et son element. */
public abstract class AbstractControl implements Control, Cloneable {

    protected boolean enabled = true;
    protected Spatial spatial;

    @Override
    public void setSpatial(Spatial spatial) {
        this.spatial = spatial;
    }

    public Spatial getSpatial() {
        return spatial;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    protected abstract void controlUpdate(float tpf);

    protected abstract void controlRender(RenderManager rm, ViewPort vp);

    @Override
    public void update(float tpf) {
        if (enabled) {
            controlUpdate(tpf);
        }
    }

    @Override
    public void render(RenderManager rm, ViewPort vp) {
        if (enabled) {
            controlRender(rm, vp);
        }
    }

    @Override
    public Control cloneForSpatial(Spatial s) {
        try {
            AbstractControl c = (AbstractControl) super.clone();
            c.spatial = null;
            return c;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
}
