package fr.eloane.gs.engine.scene;

import fr.eloane.gs.engine.math.Matrix4f;
import fr.eloane.gs.engine.math.Quaternion;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.queue.RenderQueue;
import fr.eloane.gs.engine.scene.control.Control;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Element de la scene : position, rotation et echelle relatives a son parent, visibilite,
 * file de rendu et controles. Memes regles que jMonkeyEngine.
 */
public abstract class Spatial implements Cloneable {

    /** Visibilite : Always cache l'element et ses enfants. */
    public enum CullHint {
        Inherit, Dynamic, Always, Never
    }

    protected String name;
    protected Node parent;
    protected Vector3f localTranslation = new Vector3f();
    protected Quaternion localRotation = new Quaternion();
    protected Vector3f localScale = new Vector3f(1, 1, 1);
    protected CullHint cullHint = CullHint.Inherit;
    protected RenderQueue.Bucket queueBucket = RenderQueue.Bucket.Inherit;
    protected List<Control> controls = new ArrayList<>();
    private java.util.Map<String, Object> userData;

    protected Spatial(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Node getParent() {
        return parent;
    }

    public boolean removeFromParent() {
        if (parent != null) {
            parent.detachChild(this);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ transformations

    public Vector3f getLocalTranslation() {
        return localTranslation;
    }

    public void setLocalTranslation(Vector3f v) {
        localTranslation.set(v);
    }

    public void setLocalTranslation(float x, float y, float z) {
        localTranslation.set(x, y, z);
    }

    public Spatial move(float x, float y, float z) {
        localTranslation.addLocal(x, y, z);
        return this;
    }

    public Spatial move(Vector3f v) {
        localTranslation.addLocal(v);
        return this;
    }

    public Quaternion getLocalRotation() {
        return localRotation;
    }

    public void setLocalRotation(Quaternion q) {
        localRotation.set(q);
    }

    public Spatial rotate(Quaternion q) {
        localRotation.multLocal(q);
        return this;
    }

    public Spatial rotate(float xAngle, float yAngle, float zAngle) {
        return rotate(new Quaternion().fromAngles(xAngle, yAngle, zAngle));
    }

    public Vector3f getLocalScale() {
        return localScale;
    }

    public void setLocalScale(float s) {
        localScale.set(s, s, s);
    }

    public void setLocalScale(float x, float y, float z) {
        localScale.set(x, y, z);
    }

    public void setLocalScale(Vector3f s) {
        localScale.set(s);
    }

    public Spatial scale(float s) {
        localScale.multLocal(s);
        return this;
    }

    public Vector3f getWorldScale() {
        Vector3f s = localScale.clone();
        return parent == null ? s : s.multLocal(parent.getWorldScale());
    }

    public Quaternion getWorldRotation() {
        return parent == null ? localRotation.clone() : parent.getWorldRotation().multLocal(localRotation);
    }

    public Vector3f getWorldTranslation() {
        if (parent == null) {
            return localTranslation.clone();
        }
        Vector3f t = localTranslation.mult(parent.getWorldScale());
        parent.getWorldRotation().multLocal(t);
        return t.addLocal(parent.getWorldTranslation());
    }

    /** Matrice monde (T * R * S), du haut vers le bas. */
    public Matrix4f getWorldMatrix() {
        Matrix4f local = new Matrix4f().fromTransform(localTranslation, localRotation, localScale);
        return parent == null ? local : new Matrix4f().mult(parent.getWorldMatrix(), local);
    }

    /** Rien a faire : les transformations du monde sont calculees a la demande. */
    public void updateGeometricState() {
    }

    public void lookAt(Vector3f position, Vector3f up) {
        Vector3f dir = position.subtract(getWorldTranslation());
        Quaternion q = new Quaternion().lookAt(dir, up);
        if (parent != null) {
            q = parent.getWorldRotation().inverse().multLocal(q);
        }
        setLocalRotation(q);
    }

    // ------------------------------------------------------------------ rendu

    public CullHint getCullHint() {
        return cullHint;
    }

    public CullHint getLocalCullHint() {
        return cullHint;
    }

    public void setCullHint(CullHint hint) {
        cullHint = hint;
    }

    /** Vrai si cet element et tous ses parents sont visibles. */
    public boolean isVisibleInTree() {
        for (Spatial s = this; s != null; s = s.parent) {
            if (s.cullHint == CullHint.Always) {
                return false;
            }
        }
        return true;
    }

    public RenderQueue.Bucket getLocalQueueBucket() {
        return queueBucket;
    }

    public void setQueueBucket(RenderQueue.Bucket b) {
        queueBucket = b;
    }

    /** File effective : la sienne, sinon celle du parent le plus proche, sinon Opaque. */
    public RenderQueue.Bucket getQueueBucket() {
        for (Spatial s = this; s != null; s = s.parent) {
            if (s.queueBucket != RenderQueue.Bucket.Inherit) {
                return s.queueBucket;
            }
        }
        return RenderQueue.Bucket.Opaque;
    }

    // ------------------------------------------------------------------ controles

    public void addControl(Control c) {
        controls.add(c);
        c.setSpatial(this);
    }

    public boolean removeControl(Control c) {
        boolean r = controls.remove(c);
        if (r) {
            c.setSpatial(null);
        }
        return r;
    }

    public void removeControl(Class<? extends Control> type) {
        for (int i = controls.size() - 1; i >= 0; i--) {
            if (type.isInstance(controls.get(i))) {
                controls.remove(i).setSpatial(null);
            }
        }
    }

    public <T extends Control> T getControl(Class<T> type) {
        for (Control c : controls) {
            if (type.isInstance(c)) {
                return type.cast(c);
            }
        }
        return null;
    }

    public int getNumControls() {
        return controls.size();
    }

    /** Controles de cet element puis de ses enfants (appele a chaque pas du jeu). */
    public void updateLogicalState(float tpf) {
        for (Control c : new ArrayList<>(controls)) {
            c.update(tpf);
        }
    }

    /** Avant le trace : controles des elements visibles (orientation des sprites...). */
    public void runControlRender(fr.eloane.gs.engine.renderer.RenderManager rm, fr.eloane.gs.engine.renderer.ViewPort vp) {
        for (Control c : new ArrayList<>(controls)) {
            c.render(rm, vp);
        }
    }

    // ------------------------------------------------------------------ divers

    public void setUserData(String key, Object value) {
        if (userData == null) {
            userData = new java.util.HashMap<>();
        }
        userData.put(key, value);
    }

    @SuppressWarnings("unchecked")
    public <T> T getUserData(String key) {
        return userData == null ? null : (T) userData.get(key);
    }

    public void depthFirstTraversal(Consumer<Spatial> visitor) {
        visitor.accept(this);
    }

    /** Copie ; {@code cloneMaterials} : materiaux copies aussi (maillages partages). */
    public Spatial clone(boolean cloneMaterials) {
        try {
            Spatial s = (Spatial) super.clone();
            s.parent = null;
            s.localTranslation = localTranslation.clone();
            s.localRotation = localRotation.clone();
            s.localScale = localScale.clone();
            s.userData = userData == null ? null : new java.util.HashMap<>(userData);
            s.controls = new ArrayList<>();
            for (Control c : controls) {
                s.addControl(c.cloneForSpatial(s));
            }
            return s;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    public Spatial clone() {
        return clone(true);
    }

    @Override
    public String toString() {
        return name + " (" + getClass().getSimpleName() + ")";
    }
}
