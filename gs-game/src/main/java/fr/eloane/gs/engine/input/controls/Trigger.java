package fr.eloane.gs.engine.input.controls;

/** Ce qui declenche une action : une touche, un bouton ou un axe de la souris. */
public interface Trigger {

    /** Identifiant unique du declencheur. */
    int triggerHashCode();
}
