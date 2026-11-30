package com.pps.parapente.sync;

import org.json.JSONObject;

import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * Compte de connexion tel qu'il est enregistré dans la table "utilisateurs" de Supabase
 */
public class CompteDistant {

    private final String identifiant;
    private final String motDePasseHache;
    private final String role;
    private final boolean actif;
    /** Date de dernière modification en ligne, null si inconnue */
    private final Instant majLe;

    public CompteDistant(String identifiant, String motDePasseHache, String role, boolean actif, Instant majLe) {
        this.identifiant = identifiant;
        this.motDePasseHache = motDePasseHache;
        this.role = role;
        this.actif = actif;
        this.majLe = majLe;
    }

    /** Lit une ligne renvoyée par Supabase et retourne null si elle n'a pas d'identifiant */
    public static CompteDistant depuisJson(JSONObject ligne) {
        String identifiant = ligne.optString("identifiant", "").trim();
        if (identifiant.isEmpty()) return null;
        return new CompteDistant(
                identifiant,
                ligne.optString("mot_de_passe", ""),
                ligne.optString("role", ""),
                ligne.optBoolean("actif", true),
                lireDate(ligne.optString("updated_at", null)));
    }

    static Instant lireDate(String texte) {
        if (texte == null || texte.isBlank() || "null".equals(texte)) return null;
        try {
            return OffsetDateTime.parse(texte).toInstant();
        } catch (Exception e) {
            try {
                return Instant.parse(texte);
            } catch (Exception e2) {
                return null;
            }
        }
    }

    public String getIdentifiant() { return identifiant; }
    public String getMotDePasseHache() { return motDePasseHache; }
    public String getRole() { return role; }
    public boolean isActif() { return actif; }
    public Instant getMajLe() { return majLe; }
}
