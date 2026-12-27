package fr.eloane.gs.engine.scene.control;

import fr.eloane.gs.engine.math.Quaternion;
import fr.eloane.gs.engine.math.Vector3f;
import fr.eloane.gs.engine.renderer.Camera;
import fr.eloane.gs.engine.renderer.RenderManager;
import fr.eloane.gs.engine.renderer.ViewPort;
import fr.eloane.gs.engine.scene.Node;

/** Tourne l'element face a la camera avant chaque trace (alignement « Screen » de jME). */
public class BillboardControl extends AbstractControl {

    public enum Alignment {
        Screen, Camera, AxialY, AxialZ
    }

    private Alignment alignment = Alignment.Screen;

    public void setAlignment(Alignment a) {
        alignment = a;
    }

    public Alignment getAlignment() {
        return alignment;
    }

    @Override
    protected void controlUpdate(float tpf) {
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        Camera cam = vp.getCamera();
        Quaternion rot;
        if (alignment == Alignment.AxialY) {
            Vector3f d = cam.getLocation().subtract(spatial.getWorldTranslation());
            d.y = 0;
            if (d.lengthSquared() < 1e-8f) {
                return;
            }
            rot = new Quaternion().lookAt(d, Vector3f.UNIT_Y);
        } else {
            // plan parallele a l'ecran : X = droite de la camera, Y = haut, Z = vers la camera
            rot = new Quaternion().fromAxes(cam.getLeft().negate(), cam.getUp(), cam.getDirection().negate());
        }
        Node parent = spatial.getParent();
        if (parent != null) {
            rot = parent.getWorldRotation().inverse().multLocal(rot);
            rot.normalizeLocal();
        }
        spatial.setLocalRotation(rot);
    }
}
