package fr.eloane.gs.engine.system;

/** Reglages de la fenetre (titre) ; le reste est tenu par le kit (F10, F11, F12). */
public class AppSettings {

    private String title = "";

    public AppSettings(boolean defaults) {
    }

    public void setTitle(String t) {
        title = t;
    }

    public String getTitle() {
        return title;
    }
}
