package fr.eloane.gs.engine.renderer;

import fr.eloane.gs.engine.material.Material;
import fr.eloane.gs.engine.material.RenderState;
import fr.eloane.gs.engine.math.ColorRGBA;
import fr.eloane.gs.engine.math.Matrix4f;
import fr.eloane.gs.engine.renderer.queue.RenderQueue;
import fr.eloane.gs.engine.scene.Geometry;
import fr.eloane.gs.engine.scene.Mesh;
import fr.eloane.gs.engine.scene.Node;
import fr.eloane.gs.engine.scene.Spatial;
import fr.eloane.gs.engine.scene.VertexBuffer;
import fr.eloane.gs.engine.texture.Image;
import fr.eloane.gs.engine.texture.Texture;
import fr.eloane.kit.display.Gl;
import java.lang.ref.PhantomReference;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Trace de la scene sur le {@link Gl} du kit (OpenGL 2.1 sur PC, GLES 2.0 sur Android), dans
 * l'ordre de jME : Opaque, Transparent (du plus loin au plus pres), effet de verre, Translucent,
 * puis l'interface en projection orthogonale. L'assombrissement a la distance du jeu
 * ({@link SceneShade}) est fait par fragment, a la profondeur de chaque surface du decor : le
 * resultat de l'ancien post-traitement, sans relire la profondeur.
 */
public final class GlRenderer {

    private static final int GL_UNSIGNED_INT = 0x1405;
    private static final int GL_PACK_ALIGNMENT = 0x0D05;

    private static final String VS = """
            attribute vec3 aPos;
            attribute vec2 aUv;
            uniform mat4 uModel;
            uniform mat4 uView;
            uniform mat4 uProj;
            uniform vec4 uColor;
            varying vec2 vUv;
            varying float vDepth;
            varying vec4 vColor;
            void main() {
                vec4 eye = uView * (uModel * vec4(aPos, 1.0));
                vUv = aUv;
                vDepth = -eye.z;
                vColor = uColor;
                gl_Position = uProj * eye;
            }
            """;

    /**
     * Gerbe d'etincelles, animee par le GPU : aPos est la vitesse initiale, aUv le coin du
     * rectangle, aLife la duree de vie ; tout le reste se deduit du temps ecoule. Rectangles
     * paralleles a l'ecran, qui retrecissent et s'eteignent (melange additif, alpha premultiplie).
     */
    private static final String SPARKS_VS = """
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute float aLife;
            uniform mat4 uModel;
            uniform mat4 uView;
            uniform mat4 uProj;
            uniform float uTime;
            uniform float uStepTime;
            uniform float uGravity;
            uniform vec2 uSizes;
            uniform vec4 uColor;
            uniform vec4 uEndColor;
            varying vec2 vUv;
            varying float vDepth;
            varying vec4 vColor;
            void main() {
                float k = min(uTime / aLife, 1.0);
                vec3 p = aPos * uTime;
                p.y -= uGravity * uTime * (uTime + uStepTime) * 0.5;
                vec4 eye = uView * (uModel * vec4(p, 1.0));
                float size = k < 1.0 ? mix(uSizes.x, uSizes.y, k) : 0.0;
                eye.xy += (aUv - 0.5) * size;
                vec4 c = mix(uColor, uEndColor, k);
                vUv = aUv;
                vDepth = -eye.z;
                vColor = vec4(c.rgb * c.a, c.a);
                gl_Position = uProj * eye;
            }
            """;

    /** Unshaded de jME (couleur x texture, seuil d'alpha) + ombrage du jeu a la profondeur. */
    private static final String FS = """
            uniform sampler2D uTex;
            uniform sampler2D uTable;
            uniform float uHasTex;
            uniform float uDiscard;
            uniform float uShade;
            uniform float uMaxDist;
            uniform float uBright;
            varying vec2 vUv;
            varying float vDepth;
            varying vec4 vColor;
            void main() {
                vec4 c = vColor;
                if (uHasTex > 0.5) {
                    c *= texture2D(uTex, vUv);
                }
                if (c.a < uDiscard) {
                    discard;
                }
                if (uShade > 0.5) {
                    vec3 k = texture2D(uTable, vec2(clamp(vDepth / uMaxDist, 0.0, 1.0), 0.5)).rgb * 2.0;
                    c.rgb = min(c.rgb * k * (1.0 + uBright / 128.0), vec3(1.0));
                }
                gl_FragColor = c;
            }
            """;

    /**
     * Sprites de la table 15 en 24 bits : la couleur du sprite est ignoree, chaque canal
     * du decor devient la moyenne du pixel et de son voisin de droite (a l'echelle de 320).
     */
    private static final String GLASS_FS = """
            uniform sampler2D uTex;
            uniform sampler2D uScene;
            uniform vec2 uInvRes;
            uniform float uStep;
            varying vec2 vUv;
            varying float vDepth;
            void main() {
                if (texture2D(uTex, vUv).a < 0.5) {
                    discard;
                }
                vec2 p = gl_FragCoord.xy * uInvRes;
                vec3 a = texture2D(uScene, p).rgb;
                vec3 b = texture2D(uScene, p + vec2(uStep, 0.0)).rgb;
                gl_FragColor = vec4((a + b) * 0.5, 1.0);
            }
            """;

    private static final String COPY_VS = """
            attribute vec2 aPos;
            varying vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
            """;

    private static final String COPY_FS = """
            uniform sampler2D uTex;
            varying vec2 vUv;
            void main() {
                gl_FragColor = vec4(texture2D(uTex, vUv).rgb, 1.0);
            }
            """;

    /** Largeur de la vue du jeu : la moyenne du verre se fait avec le pixel voisin a cette echelle. */
    private static final float VIEW_WIDTH = 320f;

    private static int contexts;

    private Gl gl;
    private int context;

    private Program main;
    private Program sparks;
    private Program glass;
    private int copy;
    private int copyTex;
    private int quad;

    // images hors ecran : A, et B (meme profondeur) pour le verre
    private int fboA;
    private int fboB;
    private int texA;
    private int texB;
    private int depth;
    private int fbW;
    private int fbH;

    private SceneShade shade;
    private Consumer<ByteBuffer> sceneCapture;
    private int captureW;
    private int captureH;
    private Consumer<ByteBuffer> finalCapture;
    private int finalW;
    private int finalH;

    private final List<Item> opaque = new ArrayList<>();
    private final List<Item> transparent = new ArrayList<>();
    private final List<Item> translucent = new ArrayList<>();
    private final List<Item> glassItems = new ArrayList<>();
    private final List<Item> gui = new ArrayList<>();
    private final float[] planes = new float[24];

    private record Item(Geometry g, Matrix4f world, float key) {
    }

    private static final class Program {
        final int id;
        final int model;
        final int view;
        final int proj;
        final int tex;
        final int table;
        final int color;
        final int hasTex;
        final int discard;
        final int shade;
        final int maxDist;
        final int bright;
        final int scene;
        final int invRes;
        final int step;
        final int time;
        final int stepTime;
        final int gravity;
        final int sizes;
        final int endColor;

        Program(Gl gl, String vs, String fs, String... attributes) {
            id = gl.program(vs, fs, attributes);
            model = gl.glGetUniformLocation(id, "uModel");
            view = gl.glGetUniformLocation(id, "uView");
            proj = gl.glGetUniformLocation(id, "uProj");
            time = gl.glGetUniformLocation(id, "uTime");
            stepTime = gl.glGetUniformLocation(id, "uStepTime");
            gravity = gl.glGetUniformLocation(id, "uGravity");
            sizes = gl.glGetUniformLocation(id, "uSizes");
            endColor = gl.glGetUniformLocation(id, "uEndColor");
            tex = gl.glGetUniformLocation(id, "uTex");
            table = gl.glGetUniformLocation(id, "uTable");
            color = gl.glGetUniformLocation(id, "uColor");
            hasTex = gl.glGetUniformLocation(id, "uHasTex");
            discard = gl.glGetUniformLocation(id, "uDiscard");
            shade = gl.glGetUniformLocation(id, "uShade");
            maxDist = gl.glGetUniformLocation(id, "uMaxDist");
            bright = gl.glGetUniformLocation(id, "uBright");
            scene = gl.glGetUniformLocation(id, "uScene");
            invRes = gl.glGetUniformLocation(id, "uInvRes");
            step = gl.glGetUniformLocation(id, "uStep");
        }
    }

    /** Donnees d'un maillage sur le GPU. */
    private static final class GpuMesh {
        int pos;
        int uv;
        int life;
        int index;
        int count;
        int indexType;
        boolean indexed;
        int version = -1;
    }

    /**
     * Objets du GPU d'un maillage ou d'une texture que le jeu n'utilise plus (niveau quitte,
     * texte remplace...) : liberes a l'image suivante, une fois l'objet Java ramasse.
     */
    private static final class Garbage extends PhantomReference<Object> {
        final int context;
        final GpuMesh mesh;
        final int texture;

        Garbage(Object owner, ReferenceQueue<Object> queue, int context, GpuMesh mesh, int texture) {
            super(owner, queue);
            this.context = context;
            this.mesh = mesh;
            this.texture = texture;
        }
    }

    private final ReferenceQueue<Object> unused = new ReferenceQueue<>();
    /** Garde les references elles-memes en vie jusqu'a la liberation. */
    private final Set<Garbage> tracked = new HashSet<>();

    private void freeUnused() {
        Reference<?> r;
        while ((r = unused.poll()) != null) {
            Garbage g = (Garbage) r;
            tracked.remove(g);
            if (g.context != context) {
                continue;                                  // contexte perdu : ses objets aussi
            }
            if (g.mesh != null) {
                for (int b : new int[] {g.mesh.pos, g.mesh.uv, g.mesh.life, g.mesh.index}) {
                    if (b != 0) {
                        gl.glDeleteBuffer(b);
                    }
                }
            } else {
                gl.glDeleteTexture(g.texture);
            }
        }
    }

    // ------------------------------------------------------------------ contexte

    /** Contexte OpenGL neuf : textures et maillages sont renvoyes a leur prochaine utilisation. */
    public void init(Gl gl) {
        this.gl = gl;
        context = ++contexts;
        tracked.clear();
        main = new Program(gl, VS, FS, "aPos", "aUv");
        sparks = new Program(gl, SPARKS_VS, FS, "aPos", "aUv", "aLife");
        glass = new Program(gl, VS, GLASS_FS, "aPos", "aUv");
        copy = gl.program(COPY_VS, COPY_FS, "aPos");
        copyTex = gl.glGetUniformLocation(copy, "uTex");
        quad = gl.glGenBuffer();
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, quad);
        gl.glBufferData(Gl.GL_ARRAY_BUFFER, floats(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}), Gl.GL_STATIC_DRAW);
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, 0);
        fboA = 0;
        fbW = 0;
        fbH = 0;
    }

    public boolean ready() {
        return gl != null;
    }

    public void setShade(SceneShade s) {
        shade = s;
    }

    /**
     * Demande, une fois, l'image de la vue apres ses effets et avant l'interface, en RGBA,
     * rangees du bas vers le haut, ramenee a {@code w x h}.
     */
    public void captureScene(int w, int h, Consumer<ByteBuffer> to) {
        captureW = w;
        captureH = h;
        sceneCapture = to;
    }

    /** Demande, une fois, l'image entiere (interface comprise), a la taille du rendu ({@link #lastWidth}). */
    public void captureFinal(Consumer<ByteBuffer> to) {
        finalCapture = to;
    }

    public int lastWidth() {
        return finalW;
    }

    public int lastHeight() {
        return finalH;
    }

    // ------------------------------------------------------------------ image

    /**
     * Trace une image : {@code root} vue par {@code cam}, puis {@code guiRoot} en coordonnees de
     * l'ecran virtuel ({@code cam.getWidth() x cam.getHeight()}), dans le framebuffer lie.
     */
    public void render(Camera cam, ViewPort vp, RenderManager rm, Node root, Node guiRoot, int w, int h) {
        int out = gl.glGetInteger(Gl.GL_FRAMEBUFFER_BINDING);
        finalW = w;
        finalH = h;
        freeUnused();
        targets(w, h);

        // ---------------------------------------------------------- 3D, dans A
        gl.glBindFramebuffer(Gl.GL_FRAMEBUFFER, fboA);
        gl.glViewport(0, 0, w, h);
        ColorRGBA bg = vp.getBackgroundColor();
        gl.glDepthMask(true);
        gl.glColorMask(true, true, true, true);
        gl.glClearColor(bg.r, bg.g, bg.b, 1);
        gl.glClear(Gl.GL_COLOR_BUFFER_BIT | Gl.GL_DEPTH_BUFFER_BIT);

        Matrix4f view = cam.getViewMatrix();
        Matrix4f proj = cam.getProjectionMatrix();
        Matrix4f viewProj = new Matrix4f().mult(proj, view);
        frustum(viewProj);
        opaque.clear();
        transparent.clear();
        translucent.clear();
        glassItems.clear();
        gui.clear();
        camera(main, view, proj);
        camera(sparks, view, proj);
        collect(root, null, RenderQueue.Bucket.Opaque, true, cam, vp, rm, false);
        opaque.sort(Comparator.comparingInt((Item i) -> System.identityHashCode(i.g.getMaterial())));
        transparent.sort((a, b) -> Float.compare(b.key, a.key));
        translucent.sort((a, b) -> Float.compare(b.key, a.key));

        for (Item i : opaque) {
            draw(i, true);
        }
        for (Item i : transparent) {
            draw(i, true);
        }
        int sceneTex = texA;
        if (!glassItems.isEmpty()) {
            // copie de A dans B (meme profondeur), puis le verre dans B en lisant A
            gl.glBindFramebuffer(Gl.GL_FRAMEBUFFER, fboB);
            blit(texA);
            gl.glEnable(Gl.GL_DEPTH_TEST);
            gl.glDepthFunc(Gl.GL_LEQUAL);
            gl.glDepthMask(false);
            gl.glDisable(Gl.GL_BLEND);
            gl.glDisable(Gl.GL_CULL_FACE);
            camera(glass, view, proj);
            gl.glActiveTexture(Gl.GL_TEXTURE2);
            gl.glBindTexture(Gl.GL_TEXTURE_2D, texA);
            gl.glUniform1i(glass.scene, 2);
            gl.glUniform2f(glass.invRes, 1f / w, 1f / h);
            gl.glUniform1f(glass.step, 1f / VIEW_WIDTH);
            for (Item i : glassItems) {
                drawGlass(i);
            }
            sceneTex = texB;
        }
        for (Item i : translucent) {
            draw(i, true);
        }
        if (sceneCapture != null) {
            Consumer<ByteBuffer> to = sceneCapture;
            sceneCapture = null;
            to.accept(read(w, h, captureW, captureH));
        }

        // ---------------------------------------------------------- vers l'image du kit
        gl.glBindFramebuffer(Gl.GL_FRAMEBUFFER, out);
        gl.glViewport(0, 0, w, h);
        blit(sceneTex);

        // ---------------------------------------------------------- interface
        collect(guiRoot, null, RenderQueue.Bucket.Gui, false, cam, vp, rm, true);
        gui.sort(Comparator.comparingDouble(Item::key));
        Matrix4f ortho = new Matrix4f().ortho(0, cam.getWidth(), 0, cam.getHeight(), -10000, 10000);
        camera(main, new Matrix4f(), ortho);
        for (Item i : gui) {
            draw(i, false);
        }
        if (finalCapture != null) {
            Consumer<ByteBuffer> to = finalCapture;
            finalCapture = null;
            to.accept(read(w, h, w, h));
        }
        gl.glDisable(Gl.GL_BLEND);
        gl.glDisable(Gl.GL_CULL_FACE);
        gl.glDisable(Gl.GL_DEPTH_TEST);
        gl.glDepthMask(true);
        gl.glColorMask(true, true, true, true);
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, 0);
        gl.glBindBuffer(Gl.GL_ELEMENT_ARRAY_BUFFER, 0);
        gl.glActiveTexture(Gl.GL_TEXTURE0);
    }

    private void targets(int w, int h) {
        if (fboA != 0 && w == fbW && h == fbH) {
            return;
        }
        if (fboA != 0) {
            gl.glDeleteFramebuffer(fboA);
            gl.glDeleteFramebuffer(fboB);
            gl.glDeleteTexture(texA);
            gl.glDeleteTexture(texB);
            gl.glDeleteRenderbuffer(depth);
        }
        fbW = w;
        fbH = h;
        texA = colorTexture(w, h);
        texB = colorTexture(w, h);
        depth = gl.glGenRenderbuffer();
        gl.glBindRenderbuffer(Gl.GL_RENDERBUFFER, depth);
        gl.glRenderbufferStorage(Gl.GL_RENDERBUFFER, Gl.GL_DEPTH_COMPONENT16, w, h);
        gl.glBindRenderbuffer(Gl.GL_RENDERBUFFER, 0);
        fboA = framebuffer(texA);
        fboB = framebuffer(texB);
    }

    private int colorTexture(int w, int h) {
        int t = gl.glGenTexture();
        gl.glBindTexture(Gl.GL_TEXTURE_2D, t);
        gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MIN_FILTER, Gl.GL_NEAREST);
        gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MAG_FILTER, Gl.GL_NEAREST);
        gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_S, Gl.GL_CLAMP_TO_EDGE);
        gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_T, Gl.GL_CLAMP_TO_EDGE);
        gl.glTexImage2D(Gl.GL_TEXTURE_2D, 0, Gl.GL_RGBA, w, h, 0, Gl.GL_RGBA, Gl.GL_UNSIGNED_BYTE, null);
        gl.glBindTexture(Gl.GL_TEXTURE_2D, 0);
        return t;
    }

    private int framebuffer(int tex) {
        int f = gl.glGenFramebuffer();
        gl.glBindFramebuffer(Gl.GL_FRAMEBUFFER, f);
        gl.glFramebufferTexture2D(Gl.GL_FRAMEBUFFER, Gl.GL_COLOR_ATTACHMENT0, Gl.GL_TEXTURE_2D, tex, 0);
        gl.glFramebufferRenderbuffer(Gl.GL_FRAMEBUFFER, Gl.GL_DEPTH_ATTACHMENT, Gl.GL_RENDERBUFFER, depth);
        int status = gl.glCheckFramebufferStatus(Gl.GL_FRAMEBUFFER);
        if (status != Gl.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Framebuffer incomplet : 0x" + Integer.toHexString(status));
        }
        return f;
    }

    /** Recopie une texture plein cadre, sans profondeur ni melange. */
    private void blit(int tex) {
        gl.glDisable(Gl.GL_DEPTH_TEST);
        gl.glDisable(Gl.GL_BLEND);
        gl.glDisable(Gl.GL_CULL_FACE);
        gl.glColorMask(true, true, true, true);
        gl.glUseProgram(copy);
        gl.glActiveTexture(Gl.GL_TEXTURE0);
        gl.glBindTexture(Gl.GL_TEXTURE_2D, tex);
        gl.glUniform1i(copyTex, 0);
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, quad);
        gl.glEnableVertexAttribArray(0);
        gl.glVertexAttribPointer(0, 2, Gl.GL_FLOAT, false, 0, 0);
        gl.glDisableVertexAttribArray(1);
        gl.glDrawArrays(Gl.GL_TRIANGLE_STRIP, 0, 4);
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, 0);
    }

    /** Lit le framebuffer lie ({@code w x h}) et le ramene a {@code ow x oh} (plus proche voisin). */
    private ByteBuffer read(int w, int h, int ow, int oh) {
        ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        gl.glPixelStorei(GL_PACK_ALIGNMENT, 1);
        gl.glReadPixels(0, 0, w, h, Gl.GL_RGBA, Gl.GL_UNSIGNED_BYTE, px);
        if (ow == w && oh == h) {
            px.rewind();
            return px;
        }
        ByteBuffer o = ByteBuffer.allocateDirect(ow * oh * 4).order(ByteOrder.nativeOrder());
        for (int y = 0; y < oh; y++) {
            int sy = Math.min(h - 1, (int) ((y + 0.5) * h / oh));
            for (int x = 0; x < ow; x++) {
                int sx = Math.min(w - 1, (int) ((x + 0.5) * w / ow));
                o.putInt((y * ow + x) * 4, px.getInt((sy * w + sx) * 4));
            }
        }
        o.rewind();
        return o;
    }

    // ------------------------------------------------------------------ parcours

    private void collect(Spatial s, Matrix4f parent, RenderQueue.Bucket inherited, boolean cull, Camera cam,
            ViewPort vp, RenderManager rm, boolean isGui) {
        if (s.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        Matrix4f world = new Matrix4f().fromTransform(s.getLocalTranslation(), s.getLocalRotation(),
                s.getLocalScale());
        if (parent != null) {
            world = new Matrix4f().mult(parent, world);
        }
        RenderQueue.Bucket b = s.getLocalQueueBucket() == RenderQueue.Bucket.Inherit ? inherited
                : s.getLocalQueueBucket();
        boolean c = cull && s.getCullHint() != Spatial.CullHint.Never;
        s.runControlRender(rm, vp);
        if (s instanceof Node n) {
            if (n.getNumControls() > 0) {
                // un controle (billboard) a pu tourner l'element : matrice recalculee
                world = new Matrix4f().fromTransform(s.getLocalTranslation(), s.getLocalRotation(),
                        s.getLocalScale());
                if (parent != null) {
                    world = new Matrix4f().mult(parent, world);
                }
            }
            List<Spatial> kids = n.getChildren();
            for (int i = 0; i < kids.size(); i++) {
                collect(kids.get(i), world, b, c, cam, vp, rm, isGui);
            }
            return;
        }
        if (!(s instanceof Geometry g) || g.getMesh() == null || g.getMaterial() == null) {
            return;
        }
        if (s.getNumControls() > 0) {
            world = new Matrix4f().fromTransform(s.getLocalTranslation(), s.getLocalRotation(), s.getLocalScale());
            if (parent != null) {
                world = new Matrix4f().mult(parent, world);
            }
        }
        if (isGui || b == RenderQueue.Bucket.Gui) {
            gui.add(new Item(g, world, world.m[14]));
            return;
        }
        float[] bound = g.getMesh().bound();
        float[] center = world.transform(bound[0], bound[1], bound[2]);
        if (c && outside(center, bound[3] * maxScale(world))) {
            return;
        }
        float dx = center[0] - cam.getLocation().x;
        float dy = center[1] - cam.getLocation().y;
        float dz = center[2] - cam.getLocation().z;
        Item item = new Item(g, world, dx * dx + dy * dy + dz * dz);
        if (Material.GLASS.equals(g.getMaterial().getMaterialDef().getAssetName())) {
            glassItems.add(item);
            return;
        }
        switch (b) {
            case Transparent -> transparent.add(item);
            case Translucent -> translucent.add(item);
            default -> opaque.add(item);
        }
    }

    private static float maxScale(Matrix4f m) {
        float sx = m.m[0] * m.m[0] + m.m[1] * m.m[1] + m.m[2] * m.m[2];
        float sy = m.m[4] * m.m[4] + m.m[5] * m.m[5] + m.m[6] * m.m[6];
        float sz = m.m[8] * m.m[8] + m.m[9] * m.m[9] + m.m[10] * m.m[10];
        return (float) Math.sqrt(Math.max(sx, Math.max(sy, sz)));
    }

    /** Plans du champ de vision (Gribb-Hartmann), normalises. */
    private void frustum(Matrix4f vp) {
        float[] m = vp.m;
        for (int p = 0; p < 6; p++) {
            int row = p / 2;
            float sign = p % 2 == 0 ? 1 : -1;
            float a = m[3] + sign * m[row];
            float b = m[7] + sign * m[4 + row];
            float c = m[11] + sign * m[8 + row];
            float d = m[15] + sign * m[12 + row];
            float len = (float) Math.sqrt(a * a + b * b + c * c);
            planes[p * 4] = a / len;
            planes[p * 4 + 1] = b / len;
            planes[p * 4 + 2] = c / len;
            planes[p * 4 + 3] = d / len;
        }
    }

    private boolean outside(float[] c, float r) {
        for (int p = 0; p < 6; p++) {
            if (planes[p * 4] * c[0] + planes[p * 4 + 1] * c[1] + planes[p * 4 + 2] * c[2] + planes[p * 4 + 3]
                    < -r) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ trace

    /** Vue et projection du programme, communes a tous les objets qui suivent. */
    private void camera(Program p, Matrix4f view, Matrix4f proj) {
        gl.glUseProgram(p.id);
        gl.glUniformMatrix4fv(p.view, view.m);
        gl.glUniformMatrix4fv(p.proj, proj.m);
    }

    private void draw(Item it, boolean scene) {
        Geometry g = it.g;
        Material m = g.getMaterial();
        boolean burst = Material.SPARKS.equals(m.getMaterialDef().getAssetName());
        Program p = burst ? sparks : main;
        GpuMesh gm = upload(g.getMesh());
        if (gm == null || gm.count == 0) {
            return;
        }
        RenderState rs = m.getAdditionalRenderState();
        gl.glColorMask(rs.isColorWrite(), rs.isColorWrite(), rs.isColorWrite(), rs.isColorWrite());
        state(rs, scene);
        gl.glUseProgram(p.id);
        gl.glUniformMatrix4fv(p.model, it.world.m);
        if (burst) {
            ColorRGBA end = m.getColor("EndColor");
            gl.glUniform4f(p.endColor, end.r, end.g, end.b, end.a);
            gl.glUniform1f(p.time, m.getFloat("Time", 0));
            gl.glUniform1f(p.stepTime, m.getFloat("StepTime", 0));
            gl.glUniform1f(p.gravity, m.getFloat("Gravity", 0));
            gl.glUniform2f(p.sizes, m.getFloat("StartSize", 0), m.getFloat("EndSize", 0));
        }
        ColorRGBA c = m.getColor("Color");
        if (c == null) {
            gl.glUniform4f(p.color, 1, 1, 1, 1);
        } else {
            gl.glUniform4f(p.color, c.r, c.g, c.b, c.a);
        }
        Texture t = m.getTexture("ColorMap");
        gl.glActiveTexture(Gl.GL_TEXTURE0);
        if (t != null && bind(t)) {
            gl.glUniform1i(p.tex, 0);
            gl.glUniform1f(p.hasTex, 1);
        } else {
            gl.glUniform1f(p.hasTex, 0);
        }
        Object th = m.getParamValue("AlphaDiscardThreshold");
        gl.glUniform1f(p.discard, th instanceof Float f ? f : -1f);
        boolean sprite = Material.SPRITE_SHADE.equals(m.getMaterialDef().getAssetName());
        RenderQueue.Bucket b = g.getQueueBucket();
        boolean shaded = scene && shade != null && shade.table() != null
                && (sprite || b != RenderQueue.Bucket.Translucent);
        if (shaded) {
            gl.glUniform1f(p.shade, 1);
            gl.glActiveTexture(Gl.GL_TEXTURE1);
            bind(shade.table());
            gl.glUniform1i(p.table, 1);
            gl.glUniform1f(p.maxDist, shade.maxDistance());
            gl.glUniform1f(p.bright, shade.brightness());
            gl.glActiveTexture(Gl.GL_TEXTURE0);
        } else {
            gl.glUniform1f(p.shade, 0);
        }
        mesh(gm);
        gl.glColorMask(true, true, true, true);
    }

    private void drawGlass(Item it) {
        GpuMesh gm = upload(it.g.getMesh());
        Texture t = it.g.getMaterial().getTexture("ColorMap");
        if (gm == null || gm.count == 0 || t == null) {
            return;
        }
        gl.glUseProgram(glass.id);
        gl.glUniformMatrix4fv(glass.model, it.world.m);
        gl.glActiveTexture(Gl.GL_TEXTURE0);
        if (!bind(t)) {
            return;
        }
        gl.glUniform1i(glass.tex, 0);
        mesh(gm);
    }

    private void state(RenderState rs, boolean scene) {
        switch (rs.getBlendMode()) {
            case Off -> gl.glDisable(Gl.GL_BLEND);
            case Alpha -> blend(Gl.GL_SRC_ALPHA, Gl.GL_ONE_MINUS_SRC_ALPHA);
            case PremultAlpha -> blend(Gl.GL_ONE, Gl.GL_ONE_MINUS_SRC_ALPHA);
            case Additive -> blend(Gl.GL_ONE, Gl.GL_ONE);
            case AlphaAdditive -> blend(Gl.GL_SRC_ALPHA, Gl.GL_ONE);
            case Modulate -> blend(Gl.GL_DST_COLOR, Gl.GL_ZERO);
            case ModulateX2 -> blend(Gl.GL_DST_COLOR, 0x0300);           // GL_SRC_COLOR
            case Color, Screen -> blend(Gl.GL_ONE, 0x0301);                 // GL_ONE_MINUS_SRC_COLOR
        }
        switch (rs.getFaceCullMode()) {
            case Off -> gl.glDisable(Gl.GL_CULL_FACE);
            case Back -> cull(Gl.GL_BACK);
            case Front -> cull(Gl.GL_FRONT);
            case FrontAndBack -> cull(Gl.GL_FRONT_AND_BACK);
        }
        if (scene && rs.isDepthTest()) {
            gl.glEnable(Gl.GL_DEPTH_TEST);
            gl.glDepthFunc(Gl.GL_LEQUAL);
        } else {
            gl.glDisable(Gl.GL_DEPTH_TEST);
        }
        gl.glDepthMask(scene && rs.isDepthWrite());
    }

    private void blend(int s, int d) {
        gl.glEnable(Gl.GL_BLEND);
        gl.glBlendFunc(s, d);
    }

    private void cull(int face) {
        gl.glEnable(Gl.GL_CULL_FACE);
        gl.glCullFace(face);
    }

    private void mesh(GpuMesh gm) {
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.pos);
        gl.glEnableVertexAttribArray(0);
        gl.glVertexAttribPointer(0, 3, Gl.GL_FLOAT, false, 0, 0);
        if (gm.uv != 0) {
            gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.uv);
            gl.glEnableVertexAttribArray(1);
            gl.glVertexAttribPointer(1, 2, Gl.GL_FLOAT, false, 0, 0);
        } else {
            gl.glDisableVertexAttribArray(1);
            gl.glVertexAttrib4f(1, 0, 0, 0, 1);
        }
        if (gm.life != 0) {
            gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.life);
            gl.glEnableVertexAttribArray(2);
            gl.glVertexAttribPointer(2, 1, Gl.GL_FLOAT, false, 0, 0);
        }
        if (gm.indexed) {
            gl.glBindBuffer(Gl.GL_ELEMENT_ARRAY_BUFFER, gm.index);
            gl.glDrawElements(Gl.GL_TRIANGLES, gm.count, gm.indexType, 0);
        } else {
            gl.glDrawArrays(Gl.GL_TRIANGLES, 0, gm.count);
        }
        if (gm.life != 0) {
            gl.glDisableVertexAttribArray(2);
        }
    }

    // ------------------------------------------------------------------ envois au GPU

    private GpuMesh upload(Mesh mesh) {
        GpuMesh gm = mesh.gpuContext == context && mesh.gpu instanceof GpuMesh x ? x : null;
        int version = mesh.version();
        if (gm != null && gm.version == version) {
            return gm;
        }
        FloatBuffer pos = mesh.getFloatBuffer(VertexBuffer.Type.Position);
        if (pos == null) {
            return null;
        }
        if (gm == null) {
            gm = new GpuMesh();
            gm.pos = gl.glGenBuffer();
            mesh.gpu = gm;
            mesh.gpuContext = context;
            tracked.add(new Garbage(mesh, unused, context, gm, 0));
        }
        gm.version = version;
        FloatBuffer uv = mesh.getFloatBuffer(VertexBuffer.Type.TexCoord);
        VertexBuffer ib = mesh.getBuffer(VertexBuffer.Type.Index);
        int vertices = pos.limit() / 3;
        Buffer idx = ib == null ? null : ib.getData();
        if (idx instanceof IntBuffer ii && vertices > 0xFFFF && gl.es()) {
            // GLES 2.0 sans indices 32 bits : triangles deplies
            int n = ii.limit();
            FloatBuffer p2 = FloatBuffer.allocate(n * 3);
            FloatBuffer u2 = uv == null ? null : FloatBuffer.allocate(n * 2);
            for (int k = 0; k < n; k++) {
                int v = ii.get(k);
                p2.put(pos.get(v * 3)).put(pos.get(v * 3 + 1)).put(pos.get(v * 3 + 2));
                if (u2 != null) {
                    u2.put(uv.get(v * 2)).put(uv.get(v * 2 + 1));
                }
            }
            p2.flip();
            pos = p2;
            if (u2 != null) {
                u2.flip();
                uv = u2;
            }
            idx = null;
        }
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.pos);
        gl.glBufferData(Gl.GL_ARRAY_BUFFER, direct(pos), Gl.GL_STATIC_DRAW);
        if (uv != null) {
            if (gm.uv == 0) {
                gm.uv = gl.glGenBuffer();
            }
            gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.uv);
            gl.glBufferData(Gl.GL_ARRAY_BUFFER, direct(uv), Gl.GL_STATIC_DRAW);
        }
        FloatBuffer life = mesh.getFloatBuffer(VertexBuffer.Type.Life);
        if (life != null) {
            if (gm.life == 0) {
                gm.life = gl.glGenBuffer();
            }
            gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, gm.life);
            gl.glBufferData(Gl.GL_ARRAY_BUFFER, direct(life), Gl.GL_STATIC_DRAW);
        }
        gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, 0);
        if (idx == null) {
            gm.indexed = false;
            gm.count = pos.limit() / 3;
            return gm;
        }
        if (gm.index == 0) {
            gm.index = gl.glGenBuffer();
        }
        gm.indexed = true;
        gl.glBindBuffer(Gl.GL_ELEMENT_ARRAY_BUFFER, gm.index);
        if (idx instanceof ShortBuffer sb) {
            gm.count = sb.limit();
            gm.indexType = Gl.GL_UNSIGNED_SHORT;
            ShortBuffer o = ByteBuffer.allocateDirect(gm.count * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
            for (int k = 0; k < gm.count; k++) {
                o.put(k, sb.get(k));
            }
            gl.glBufferData(Gl.GL_ELEMENT_ARRAY_BUFFER, o, Gl.GL_STATIC_DRAW);
        } else if (idx instanceof IntBuffer ib2) {
            gm.count = ib2.limit();
            if (vertices <= 0xFFFF) {
                ShortBuffer o = ByteBuffer.allocateDirect(gm.count * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
                for (int k = 0; k < gm.count; k++) {
                    o.put(k, (short) ib2.get(k));
                }
                gm.indexType = Gl.GL_UNSIGNED_SHORT;
                gl.glBufferData(Gl.GL_ELEMENT_ARRAY_BUFFER, o, Gl.GL_STATIC_DRAW);
            } else {
                ByteBuffer o = ByteBuffer.allocateDirect(gm.count * 4).order(ByteOrder.nativeOrder());
                for (int k = 0; k < gm.count; k++) {
                    o.putInt(k * 4, ib2.get(k));
                }
                gm.indexType = GL_UNSIGNED_INT;
                gl.glBufferData(Gl.GL_ELEMENT_ARRAY_BUFFER, o, Gl.GL_STATIC_DRAW);
            }
        }
        gl.glBindBuffer(Gl.GL_ELEMENT_ARRAY_BUFFER, 0);
        return gm;
    }

    private static FloatBuffer direct(FloatBuffer src) {
        if (src.isDirect() && src.position() == 0) {
            return src;
        }
        FloatBuffer o = ByteBuffer.allocateDirect(src.limit() * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int k = 0; k < src.limit(); k++) {
            o.put(k, src.get(k));
        }
        return o;
    }

    private static FloatBuffer floats(float[] f) {
        FloatBuffer o = ByteBuffer.allocateDirect(f.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        o.put(f).flip();
        return o;
    }

    private static boolean pow2(int n) {
        return n > 0 && (n & n - 1) == 0;
    }

    /** Lie la texture (unite active), l'envoie au GPU si besoin ; faux si elle est vide. */
    private boolean bind(Texture t) {
        Image img = t.getImage();
        if (img == null || img.getData() == null) {
            return false;
        }
        boolean fresh = t.gpuContext != context;
        if (fresh) {
            t.gpuId = gl.glGenTexture();
            t.gpuContext = context;
            tracked.add(new Garbage(t, unused, context, null, t.gpuId));
            t.gpuVersion = -1;
            t.gpuSettings = -1;
        }
        gl.glBindTexture(Gl.GL_TEXTURE_2D, t.gpuId);
        boolean pot = pow2(img.getWidth()) && pow2(img.getHeight());
        boolean mip = t.getMinFilter().usesMipMapLevels() && (pot || !gl.es());
        if (t.gpuVersion != img.version()) {
            int fmt;
            int bpp;
            switch (img.getFormat()) {
                case RGB8 -> {
                    fmt = Gl.GL_RGB;
                    bpp = 3;
                }
                case Luminance8 -> {
                    fmt = Gl.GL_LUMINANCE;
                    bpp = 1;
                }
                case Alpha8 -> {
                    fmt = Gl.GL_ALPHA;
                    bpp = 1;
                }
                default -> {
                    fmt = Gl.GL_RGBA;
                    bpp = 4;
                }
            }
            ByteBuffer src = img.getData();
            int n = img.getWidth() * img.getHeight() * bpp;
            ByteBuffer data;
            if (src.isDirect() && src.position() == 0 && src.limit() >= n) {
                data = src;
            } else {
                data = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());
                for (int k = 0; k < Math.min(n, src.limit()); k++) {
                    data.put(k, src.get(k));
                }
            }
            gl.glPixelStorei(Gl.GL_UNPACK_ALIGNMENT, bpp == 4 ? 4 : 1);
            gl.glTexImage2D(Gl.GL_TEXTURE_2D, 0, fmt, img.getWidth(), img.getHeight(), 0, fmt, Gl.GL_UNSIGNED_BYTE,
                    data);
            gl.glPixelStorei(Gl.GL_UNPACK_ALIGNMENT, 4);
            if (mip) {
                gl.glGenerateMipmap(Gl.GL_TEXTURE_2D);
            }
            t.gpuVersion = img.version();
            t.gpuSettings = -1;
        }
        if (t.gpuSettings != t.settingsKey()) {
            int min = switch (t.getMinFilter()) {
                case NearestNoMipMaps -> Gl.GL_NEAREST;
                case BilinearNoMipMaps -> Gl.GL_LINEAR;
                case NearestNearestMipMap -> mip ? Gl.GL_NEAREST_MIPMAP_NEAREST : Gl.GL_NEAREST;
                case BilinearNearestMipMap -> mip ? 0x2701 : Gl.GL_LINEAR;          // LINEAR_MIPMAP_NEAREST
                case NearestLinearMipMap -> mip ? 0x2702 : Gl.GL_NEAREST;           // NEAREST_MIPMAP_LINEAR
                case Trilinear -> mip ? Gl.GL_LINEAR_MIPMAP_LINEAR : Gl.GL_LINEAR;
            };
            int mag = t.getMagFilter() == Texture.MagFilter.Nearest ? Gl.GL_NEAREST : Gl.GL_LINEAR;
            gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MIN_FILTER, min);
            gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MAG_FILTER, mag);
            gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_S, wrap(t.getWrap(Texture.WrapAxis.S), pot));
            gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_T, wrap(t.getWrap(Texture.WrapAxis.T), pot));
            t.gpuSettings = t.settingsKey();
        }
        return true;
    }

    private int wrap(Texture.WrapMode w, boolean pot) {
        if (!pot && gl.es()) {
            return Gl.GL_CLAMP_TO_EDGE;                    // GLES 2.0 : pas de repetition hors puissances de 2
        }
        return switch (w) {
            case Repeat -> Gl.GL_REPEAT;
            case MirroredRepeat -> Gl.GL_MIRRORED_REPEAT;
            default -> Gl.GL_CLAMP_TO_EDGE;
        };
    }
}
