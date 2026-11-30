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
}
