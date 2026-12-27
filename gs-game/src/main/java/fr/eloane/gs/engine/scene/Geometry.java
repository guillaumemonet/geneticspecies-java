package fr.eloane.gs.engine.scene;

import fr.eloane.gs.engine.material.Material;

/** Maillage trace avec un materiau. */
public class Geometry extends Spatial {

    protected Mesh mesh;
    protected Material material;

    public Geometry() {
        this(null);
    }

    public Geometry(String name) {
        super(name);
    }

    public Geometry(String name, Mesh mesh) {
        super(name);
        this.mesh = mesh;
    }

    public Mesh getMesh() {
        return mesh;
    }

    public void setMesh(Mesh mesh) {
        this.mesh = mesh;
    }

    public Material getMaterial() {
        return material;
    }

    public void setMaterial(Material m) {
        material = m;
    }

    public int getTriangleCount() {
        return mesh == null ? 0 : mesh.getTriangleCount();
    }

    public int getVertexCount() {
        return mesh == null ? 0 : mesh.getVertexCount();
    }

    @Override
    public Geometry clone(boolean cloneMaterials) {
        Geometry g = (Geometry) super.clone(cloneMaterials);
        if (cloneMaterials && material != null) {
            g.material = material.clone();
        }
        return g;
    }

    @Override
    public Geometry clone() {
        return clone(true);
    }
}
