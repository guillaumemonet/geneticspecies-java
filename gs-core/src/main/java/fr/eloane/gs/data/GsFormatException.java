package fr.eloane.gs.data;

/** Fichier de donnees qui ne correspond pas au format attendu. */
public final class GsFormatException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public GsFormatException(String message) {
        super(message);
    }
}
