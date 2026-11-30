package com.pps.parapente.util;

/**
 * Message laissé par l'écran de chargement pour l'écran de connexion
 */
public final class MessageDemarrage {

    private static String message = "";

    private MessageDemarrage() {}

    public static synchronized void definir(String texte) {
        message = texte == null ? "" : texte;
    }

    /** Renvoie le message puis l'efface */
    public static synchronized String prendre() {
        String m = message;
        message = "";
        return m;
    }
}
