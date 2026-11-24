package fov.gs.jme;

import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;

/**
 * Lit une fois, sur demande, l'image rendue par la vue (apres ses filtres et avant l'interface),
 * en RGBA, lignes du bas vers le haut.
 */
final class FrameCapture implements SceneProcessor {

    private RenderManager rm;
    private ViewPort vp;
    private boolean requested;
    private boolean failed;
    private volatile ByteBuffer result;

    void request() {
        requested = true;
        failed = false;
        result = null;
    }

    /** L'image lue, une seule fois ; null tant qu'elle n'est pas prete. */
    ByteBuffer take() {
        ByteBuffer r = result;
        result = null;
        return r;
    }

    boolean failed() {
        return failed;
    }

    @Override
    public void initialize(RenderManager rm, ViewPort vp) {
        this.rm = rm;
        this.vp = vp;
    }

    @Override
    public void reshape(ViewPort vp, int w, int h) {
    }

    @Override
    public boolean isInitialized() {
        return rm != null;
    }

    @Override
    public void preFrame(float tpf) {
    }

    @Override
    public void postQueue(RenderQueue rq) {
    }

    @Override
    public void postFrame(FrameBuffer out) {
        if (!requested) {
            return;
        }
        requested = false;
        try {
            int w = vp.getCamera().getWidth();
            int h = vp.getCamera().getHeight();
            ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
            Renderer r = rm.getRenderer();
            r.readFrameBufferWithFormat(out, buf, Image.Format.RGBA8);
            result = buf;
        } catch (RuntimeException e) {
            System.err.println("Image de la vue illisible : " + e.getMessage());
            failed = true;
        }
    }

    @Override
    public void cleanup() {
    }

    @Override
    public void setProfiler(AppProfiler profiler) {
    }
}
