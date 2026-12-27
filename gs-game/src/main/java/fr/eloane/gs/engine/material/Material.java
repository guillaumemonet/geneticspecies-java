package fr.eloane.gs.engine.material;

import fr.eloane.gs.engine.asset.AssetManager;
import fr.eloane.gs.engine.math.ColorRGBA;
import fr.eloane.gs.engine.math.Vector2f;
import fr.eloane.gs.engine.texture.Texture;
import java.util.HashMap;
import java.util.Map;

/**
 * Materiau : une definition (ce que fait le shader) et ses parametres. Definitions connues :
 * <ul>
 * <li>{@link #UNSHADED} (« Common/MatDefs/Misc/Unshaded.j3md ») : ColorMap x Color,
 * AlphaDiscardThreshold ;</li>
 * <li>{@link #SPRITE_SHADE} : sprite a table, assombri a sa distance par la table du niveau ;</li>
 * <li>{@link #SPARKS} : gerbe d'etincelles animee par le GPU ;</li>
 * <li>{@link #GLASS} : sprite « verre » de la table 15 en 24 bits (moyenne avec le voisin).</li>
 * </ul>
 */
public class Material implements Cloneable {

    public static final String UNSHADED = "Common/MatDefs/Misc/Unshaded.j3md";
    public static final String SPRITE_SHADE = "fr/eloane/gs/game/SpriteShade.j3md";
    public static final String SPARKS = "Sparks";
    public static final String GLASS = "fr/eloane/gs/game/GlassMask.j3md";

    /** Definition du materiau (son nom de fichier chez jME). */
    public static final class MaterialDef {
        private final String name;

        MaterialDef(String name) {
            this.name = name;
        }

        public String getAssetName() {
            return name;
        }

        public String getName() {
            return name;
        }
    }

    private MaterialDef def;
    private Map<String, Object> params = new HashMap<>();
    private RenderState additional = new RenderState();

    public Material(AssetManager assets, String defName) {
        this.def = new MaterialDef(defName);
        if (SPRITE_SHADE.equals(defName)) {
            additional.setBlendMode(RenderState.BlendMode.PremultAlpha);
            additional.setDepthWrite(false);
            additional.setFaceCullMode(RenderState.FaceCullMode.Off);
        }
    }

    public MaterialDef getMaterialDef() {
        return def;
    }

    public RenderState getAdditionalRenderState() {
        return additional;
    }

    public void setTexture(String name, Texture t) {
        params.put(name, t);
    }

    public void setColor(String name, ColorRGBA c) {
        params.put(name, c.clone());
    }

    public void setFloat(String name, float f) {
        params.put(name, f);
    }

    public void setInt(String name, int i) {
        params.put(name, i);
    }

    public void setBoolean(String name, boolean b) {
        params.put(name, b);
    }

    public void setVector2(String name, Vector2f v) {
        params.put(name, v.clone());
    }

    public void clearParam(String name) {
        params.remove(name);
    }

    public Object getParamValue(String name) {
        return params.get(name);
    }

    public Texture getTexture(String name) {
        return params.get(name) instanceof Texture t ? t : null;
    }

    public ColorRGBA getColor(String name) {
        return params.get(name) instanceof ColorRGBA c ? c : null;
    }

    public float getFloat(String name, float otherwise) {
        return params.get(name) instanceof Float f ? f : otherwise;
    }

    public boolean getBoolean(String name) {
        return params.get(name) instanceof Boolean b && b;
    }

    @Override
    public Material clone() {
        try {
            Material m = (Material) super.clone();
            m.params = new HashMap<>(params);
            m.additional = additional.clone();
            return m;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
}
