package fr.eloane.gs.engine.input.event;

/** Evenement d'entree ; consomme, il ne declenche plus les actions. */
public abstract class InputEvent {

    private boolean consumed;

    public void setConsumed() {
        consumed = true;
    }

    public boolean isConsumed() {
        return consumed;
    }
}
