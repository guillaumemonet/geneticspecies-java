package fr.eloane.gs.engine.scene;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Groupe d'elements. */
public class Node extends Spatial {

    protected List<Spatial> children = new ArrayList<>();

    public Node() {
        this(null);
    }

    public Node(String name) {
        super(name);
    }

    public int attachChild(Spatial child) {
        if (child.parent != this) {
            if (child.parent != null) {
                child.parent.detachChild(child);
            }
            child.parent = this;
            children.add(child);
        }
        return children.size();
    }

    public int attachChildAt(Spatial child, int index) {
        if (child.parent != null) {
            child.parent.detachChild(child);
        }
        child.parent = this;
        children.add(index, child);
        return children.size();
    }

    public int detachChild(Spatial child) {
        int i = children.indexOf(child);
        if (i >= 0) {
            children.remove(i);
            child.parent = null;
        }
        return i;
    }

    public Spatial detachChildAt(int index) {
        Spatial s = children.remove(index);
        s.parent = null;
        return s;
    }

    public void detachAllChildren() {
        for (Spatial s : children) {
            s.parent = null;
        }
        children.clear();
    }

    public List<Spatial> getChildren() {
        return children;
    }

    public Spatial getChild(int i) {
        return children.get(i);
    }

    public Spatial getChild(String name) {
        for (Spatial s : children) {
            if (name.equals(s.getName())) {
                return s;
            }
            if (s instanceof Node n) {
                Spatial found = n.getChild(name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    public boolean hasChild(Spatial s) {
        return children.contains(s);
    }

    public int getQuantity() {
        return children.size();
    }

    @Override
    public void updateLogicalState(float tpf) {
        super.updateLogicalState(tpf);
        for (Spatial s : new ArrayList<>(children)) {
            s.updateLogicalState(tpf);
        }
    }

    @Override
    public void depthFirstTraversal(Consumer<Spatial> visitor) {
        for (Spatial s : new ArrayList<>(children)) {
            s.depthFirstTraversal(visitor);
        }
        visitor.accept(this);
    }

    @Override
    public Node clone(boolean cloneMaterials) {
        Node n = (Node) super.clone(cloneMaterials);
        n.children = new ArrayList<>();
        for (Spatial s : children) {
            n.attachChild(s.clone(cloneMaterials));
        }
        return n;
    }

    @Override
    public Node clone() {
        return clone(true);
    }
}
