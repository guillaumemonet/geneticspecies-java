package fov.gs.game;

import fov.gs.engine.asset.AssetManager;
import fov.gs.engine.material.Material;
import fov.gs.engine.material.RenderState;
import fov.gs.engine.math.ColorRGBA;
import fov.gs.engine.math.FastMath;
import fov.gs.engine.math.Vector3f;
import fov.gs.engine.renderer.RenderManager;
import fov.gs.engine.renderer.ViewPort;
import fov.gs.engine.renderer.queue.RenderQueue;
import fov.gs.engine.scene.Geometry;
import fov.gs.engine.scene.Node;
import fov.gs.engine.scene.control.AbstractControl;
import fov.gs.engine.scene.control.BillboardControl;
import fov.gs.engine.scene.shape.Quad;
import fov.gs.engine.texture.Image;
import fov.gs.engine.texture.Texture2D;
import fov.gs.engine.texture.image.ColorSpace;
import fov.gs.engine.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Random;

/**
 * Gerbes d'etincelles lancees par les explosions a souffle, en plus des images d'explosion du
 * jeu (ajout du portage, -Dgs.particules=off pour s'en passer). Texture : un point lumineux
 * calcule, pas d'image externe.
 */
final class Sparks {

    private static final ColorRGBA START = new ColorRGBA(1f, 0.85f, 0.45f, 1f);
    private static final ColorRGBA END = new ColorRGBA(0.8f, 0.2f, 0.05f, 0f);
    private static final float START_SIZE = 0.12f;
    private static final float END_SIZE = 0.03f;
    private static final float GRAVITY = 6f;

    private final AssetManager assets;
    private final Node parent;
    private final Random random = new Random();
    private Texture2D texture;

    Sparks(AssetManager assets, Node parent) {
        this.assets = assets;
        this.parent = parent;
    }

    private Texture2D texture() {
        if (texture == null) {
            int n = 32;
            ByteBuffer buf = BufferUtils.createByteBuffer(n * n * 4);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    float dx = (x + 0.5f) / n * 2 - 1;
                    float dy = (y + 0.5f) / n * 2 - 1;
                    float a = Math.max(0, 1 - (float) Math.sqrt(dx * dx + dy * dy));
                    // couleurs premultipliees : melange additif ponderee par l'alpha
                    byte v = (byte) Math.round(255 * a * a);
                    buf.put(v).put(v).put(v).put(v);
                }
            }
            buf.flip();
            texture = new Texture2D(new Image(Image.Format.RGBA8, n, n, buf, ColorSpace.sRGB));
        }
        return texture;
    }

    /** Gerbe proportionnee au rayon du souffle (en cases). */
    void burst(Vector3f at, int radius) {
        int count = Math.max(16, Math.min(80, radius * 6));
        Node burst = new Node("etincelles");
        burst.setQueueBucket(RenderQueue.Bucket.Transparent);
        burst.setLocalTranslation(at.x, LevelScene.WALL_HEIGHT * 0.35f, at.z);
        Particle[] ps = new Particle[count];
        Quad quad = new Quad(1, 1);
        for (int i = 0; i < count; i++) {
            Particle p = new Particle();
            p.life = 0.4f + random.nextFloat() * 0.7f;
            // vitesse initiale (0, 3.5, 0), variation 1 : direction tiree au hasard
            Vector3f dir = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1,
                    random.nextFloat() * 2 - 1);
            if (dir.lengthSquared() < 1e-6f) {
                dir.set(0, 1, 0);
            }
            p.velocity = dir.normalizeLocal().multLocal(3.5f);
            p.material = new Material(assets, Material.UNSHADED);
            p.material.setTexture("ColorMap", texture());
            p.material.setColor("Color", START.clone());
            RenderState rs = p.material.getAdditionalRenderState();
            rs.setBlendMode(RenderState.BlendMode.Additive);
            rs.setDepthWrite(false);
            rs.setFaceCullMode(RenderState.FaceCullMode.Off);
            Geometry g = new Geometry("etincelle", quad);
            g.setMaterial(p.material);
            g.setLocalTranslation(-0.5f, -0.5f, 0);
            p.pivot = new Node();
            p.pivot.attachChild(g);
            BillboardControl bc = new BillboardControl();
            bc.setAlignment(BillboardControl.Alignment.Screen);
            p.pivot.addControl(bc);
            burst.attachChild(p.pivot);
            ps[i] = p;
        }
        parent.attachChild(burst);
        burst.addControl(new AbstractControl() {
            private float t;

            @Override
            protected void controlUpdate(float tpf) {
                t += tpf;
                for (Particle p : ps) {
                    if (p.age >= p.life) {
                        continue;
                    }
                    p.age += tpf;
                    if (p.age >= p.life) {
                        p.pivot.removeFromParent();
                        continue;
                    }
                    // gravite (0, 6, 0) de jME : vers le bas
                    p.velocity.y -= GRAVITY * tpf;
                    p.position.addLocal(p.velocity.x * tpf, p.velocity.y * tpf, p.velocity.z * tpf);
                    float k = p.age / p.life;
                    float size = FastMath.interpolateLinear(k, START_SIZE, END_SIZE);
                    p.pivot.setLocalTranslation(p.position);
                    p.pivot.setLocalScale(size);
                    ColorRGBA c = p.material.getColor("Color");
                    c.interpolateLocal(START, END, k);
                    // additif premultiplie : l'alpha eteint la couleur
                    c.r *= c.a;
                    c.g *= c.a;
                    c.b *= c.a;
                }
                if (t > 1.5f) {
                    spatial.removeFromParent();
                }
            }

            @Override
            protected void controlRender(RenderManager rm, ViewPort vp) {
            }
        });
    }

    private static final class Particle {
        final Vector3f position = new Vector3f();
        Vector3f velocity;
        float life;
        float age;
        Node pivot;
        Material material;
    }
}
