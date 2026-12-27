package fr.eloane.gs.game;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.material.Material;
import fr.eloane.gs.engine.material.RenderState;
import fr.eloane.gs.engine.math.ColorRGBA;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.RenderManager;
import fr.eloane.gs.engine.renderer.ViewPort;
import fr.eloane.gs.engine.renderer.queue.RenderQueue;
import fr.eloane.gs.engine.scene.Geometry;
import fr.eloane.gs.engine.scene.Mesh;
import fr.eloane.gs.engine.scene.Node;
import fr.eloane.gs.engine.scene.Spatial;
import fr.eloane.gs.engine.scene.VertexBuffer;
import fr.eloane.gs.engine.scene.control.AbstractControl;
import fr.eloane.gs.engine.texture.Image;
import fr.eloane.gs.engine.texture.Texture2D;
import fr.eloane.gs.engine.texture.image.ColorSpace;
import fr.eloane.gs.engine.util.BufferUtils;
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
    private static final float SPEED = 3.5f;
    private static final float MAX_LIFE = 1.1f;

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

    /**
     * Gerbe proportionnee au rayon du souffle (en cases) : un seul maillage, envoye une fois ;
     * le GPU calcule ensuite la position, la taille et la couleur de chaque etincelle.
     */
    void burst(Vector3f at, int radius) {
        int count = Math.max(16, Math.min(80, radius * 6));
        float[] velocity = new float[count * 4 * 3];
        float[] corner = new float[count * 4 * 2];
        float[] life = new float[count * 4];
        short[] index = new short[count * 6];
        for (int i = 0; i < count; i++) {
            float duration = 0.4f + random.nextFloat() * 0.7f;
            Vector3f dir = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1,
                    random.nextFloat() * 2 - 1);
            if (dir.lengthSquared() < 1e-6f) {
                dir.set(0, 1, 0);
            }
            dir.normalizeLocal().multLocal(SPEED);
            for (int k = 0; k < 4; k++) {
                int v = i * 4 + k;
                velocity[v * 3] = dir.x;
                velocity[v * 3 + 1] = dir.y;
                velocity[v * 3 + 2] = dir.z;
                corner[v * 2] = k == 1 || k == 2 ? 1 : 0;
                corner[v * 2 + 1] = k >= 2 ? 1 : 0;
                life[v] = duration;
            }
            int[] quad = {0, 1, 2, 0, 2, 3};
            for (int k = 0; k < 6; k++) {
                index[i * 6 + k] = (short) (i * 4 + quad[k]);
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, velocity);
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, corner);
        mesh.setBuffer(VertexBuffer.Type.Life, 1, life);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index);

        Material m = new Material(assets, Material.SPARKS);
        m.setTexture("ColorMap", texture());
        m.setColor("Color", START);
        m.setColor("EndColor", END);
        m.setFloat("StartSize", START_SIZE);
        m.setFloat("EndSize", END_SIZE);
        m.setFloat("Gravity", GRAVITY);
        RenderState rs = m.getAdditionalRenderState();
        rs.setBlendMode(RenderState.BlendMode.Additive);
        rs.setDepthWrite(false);
        rs.setFaceCullMode(RenderState.FaceCullMode.Off);
        Geometry burst = new Geometry("etincelles", mesh);
        burst.setMaterial(m);
        burst.setQueueBucket(RenderQueue.Bucket.Transparent);
        burst.setCullHint(Spatial.CullHint.Never);         // la gerbe deborde de son maillage
        burst.setLocalTranslation(at.x, LevelScene.WALL_HEIGHT * 0.35f, at.z);
        parent.attachChild(burst);
        burst.addControl(new AbstractControl() {
            private float t;

            @Override
            protected void controlUpdate(float tpf) {
                t += tpf;
                m.setFloat("Time", t);
                m.setFloat("StepTime", tpf);
                if (t > MAX_LIFE) {
                    spatial.removeFromParent();
                }
            }

            @Override
            protected void controlRender(RenderManager rm, ViewPort vp) {
            }
        });
    }
}
