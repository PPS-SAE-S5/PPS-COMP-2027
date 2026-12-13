package com.pps.parapente.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.pps.parapente.sync.CompteDistant;
import com.pps.parapente.sync.SourceComptesDistants;

/** Base de comptes en ligne simulée en mémoire, avec possibilité de simuler une panne réseau. */
class FausseSource implements SourceComptesDistants {

    final List<CompteDistant> comptes = new ArrayList<>();
    final List<String> supprimes = new ArrayList<>();
    Exception panne;

    FausseSource avec(String identifiant) {
        comptes.add(new CompteDistant(identifiant, "hash", "PILOTE", true, null));
        return this;
    }

    @Override
    public List<CompteDistant> lister() throws Exception {
        if (panne != null) throw panne;
        return comptes;
    }

    @Override
    public Optional<CompteDistant> trouver(String identifiant) throws Exception {
        if (panne != null) throw panne;
        return comptes.stream().filter(c -> c.getIdentifiant().equalsIgnoreCase(identifiant.trim())).findFirst();
    }

    @Override
    public void supprimer(String identifiant) throws Exception {
        if (panne != null) throw panne;
        supprimes.add(identifiant);
        comptes.removeIf(c -> c.getIdentifiant().equalsIgnoreCase(identifiant));
    }
}
