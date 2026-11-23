package fov.gs.jme;

import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.jme3.scene.control.AbstractControl;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;

/**
 * Gerbes d'etincelles (systeme de particules de jME) lancees par les explosions a souffle,
 * en plus des images d'explosion du jeu. Texture : un point lumineux calcule, pas d'image
 * externe.
 */
final class Sparks {

    private final AssetManager assets;
    private final Node parent;
    private Material material;

    Sparks(AssetManager assets, Node parent) {
        this.assets = assets;
        this.parent = parent;
    }

    private Material material() {
        if (material == null) {
            int n = 32;
            ByteBuffer buf = BufferUtils.createByteBuffer(n * n * 4);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    float dx = (x + 0.5f) / n * 2 - 1;
                    float dy = (y + 0.5f) / n * 2 - 1;
                    float a = Math.max(0, 1 - (float) Math.sqrt(dx * dx + dy * dy));
                    byte v = (byte) Math.round(255 * a * a);
                    buf.put((byte) 255).put((byte) 255).put((byte) 255).put(v);
                }
            }
            buf.flip();
            material = new Material(assets, "Common/MatDefs/Misc/Particle.j3md");
            material.setTexture("Texture", new Texture2D(new Image(Image.Format.RGBA8, n, n, buf, ColorSpace.sRGB)));
            material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Additive);
            material.getAdditionalRenderState().setDepthWrite(false);
        }
        return material;
    }

    /** Gerbe proportionnee au rayon du souffle (en cases). */
    void burst(Vector3f at, int radius) {
        int count = Math.max(16, Math.min(80, radius * 6));
        ParticleEmitter e = new ParticleEmitter("etincelles", ParticleMesh.Type.Triangle, count);
        e.setMaterial(material());
        e.setQueueBucket(RenderQueue.Bucket.Transparent);
        e.setImagesX(1);
        e.setImagesY(1);
        e.setStartColor(new ColorRGBA(1f, 0.85f, 0.45f, 1f));
        e.setEndColor(new ColorRGBA(0.8f, 0.2f, 0.05f, 0f));
        e.setStartSize(0.12f);
        e.setEndSize(0.03f);
        e.setGravity(0, 6f, 0);
        e.setLowLife(0.4f);
        e.setHighLife(1.1f);
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0, 3.5f, 0));
        e.getParticleInfluencer().setVelocityVariation(1f);
        e.setParticlesPerSec(0);
        e.setLocalTranslation(at.x, LevelScene.WALL_HEIGHT * 0.35f, at.z);
        parent.attachChild(e);
        e.emitAllParticles();
        e.addControl(new AbstractControl() {
            private float t;

            @Override
            protected void controlUpdate(float tpf) {
                t += tpf;
                if (t > 1.5f) {
                    spatial.removeFromParent();
                }
            }

            @Override
            protected void controlRender(RenderManager rm, ViewPort vp) {
            }
        });
    }
}
