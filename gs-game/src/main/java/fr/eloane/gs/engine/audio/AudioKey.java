package fr.eloane.gs.engine.audio;

/** Nom d'un son (pour les messages) ; {@code stream} : son lu en flux. */
public record AudioKey(String name, boolean stream) {

    public AudioKey(String name) {
        this(name, false);
    }
}
