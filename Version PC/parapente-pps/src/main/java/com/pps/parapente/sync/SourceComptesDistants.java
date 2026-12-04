package com.pps.parapente.sync;

import java.util.List;
import java.util.Optional;

/**
 * Accès en lecture aux comptes de la base en lign
 */
public interface SourceComptesDistants {

    /** Tous les comptes en ligne mais exception si la base en ligne est injoignable */
    List<CompteDistant> lister() throws Exception;

    /** Le compte en ligne qui porte cet identifiant mais exception si la base en ligne est injoignable */
    Optional<CompteDistant> trouver(String identifiant) throws Exception;

    /**
     * Supprime le compte en ligne sauf si la base en ligne est injoignable ou refuse la suppression. 
     * Ne fait rien si le compte n'existe pas en ligne.
     */
    /**
     * Vrai si un compte en ligne porte cet identifiant mais exception si la base en ligne est injoignable
     */
    default boolean existe(String identifiant) throws Exception {
        return trouver(identifiant).isPresent();
    }

    default void supprimer(String identifiant) throws Exception {
        throw new UnsupportedOperationException("Suppression en ligne non disponible");
    }
}
