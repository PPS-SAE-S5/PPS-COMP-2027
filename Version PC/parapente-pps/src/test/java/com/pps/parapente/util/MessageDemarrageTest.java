package com.pps.parapente.util;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("MessageDemarrage — message transmis de l'écran de chargement à la connexion")
class MessageDemarrageTest {

    @AfterEach
    void nettoyer() {
        MessageDemarrage.prendre();
    }

    @Test
    @DisplayName("MD-U01 : le message est lu une seule fois")
    void lu_une_fois() {
        MessageDemarrage.definir("bonjour");
        assertEquals("bonjour", MessageDemarrage.prendre());
        assertEquals("", MessageDemarrage.prendre());
    }

    @Test
    @DisplayName("MD-U02 : null devient une chaîne vide ; le dernier message gagne")
    void null_et_ecrasement() {
        MessageDemarrage.definir(null);
        assertEquals("", MessageDemarrage.prendre());
        MessageDemarrage.definir("a");
        MessageDemarrage.definir("b");
        assertEquals("b", MessageDemarrage.prendre());
    }
}
