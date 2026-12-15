# Compte rendu de la réunion 5 - PPS

## CR n°5 le 14/12/2026 à 14h00 (durée d'environ 35 min, 45 min prévues)

</br>

- **Contexte**
	- 5ème réunion de projet pour faire une démonstration fonctionnelle de l'existant (versions ordinateur, mobile et page web) et préparer la fin du projet
        - En présentiel au Labo du Bâtiment B de l'IUT de Blagnac,
        - En visioconférence pour Jean Marie Rolando 

	- Réunion organisée pendant le [sprint 4](https://github.com/PPS-SAE-S5/PPS-COMP-2027/milestone/5) et le [sprint 5](https://github.com/PPS-SAE-S5/PPS-COMP-2027/milestone/6)\
    (menés sur la même période du 30/11/2026 au 18/12/2026)
	- Compte rendu de la réunion précédente : [Compte rendu de réunion 4](Compte%20rendu%20de%20réunion%204.md)
	- Lien vers l'ordre du jour : [ODJ 5 du 14/12/2026](https://github.com/PPS-SAE-S5/PPS-COMP-2027/blob/main/Documentation/R%C3%A9unions/ODJ%205%20-%20PPS.pdf)


- **Objectif de la réunion**
    - Faire un point sur l'avancement du projet de manière générale (depuis la [réunion 4](Compte%20rendu%20de%20réunion%204.md) pendant les sprints 4 et 5)
    - Démonstration de la version ordinateur (dernières fonctionnalités, corrections de bugs, support Windows / Mac / Linux)
    - Démonstration rapide de la page web avec le classement
    - Démonstration de la version mobile (dernières fonctionnalités, corrections de bugs, déploiement / téléchargement de l'application)
    - Définir la suite (préparation de la fin de projet, le dépôt final, rappel des technologies utilisées)

</br>

---

</br>

- **Présentation de l'application ordinateur sur Windows**

    - Présentation de toutes les fonctionnalités de l'application et des nouveautés :
    - Page de connexion
        - ![Page de connexion](../../Documentation/Sprint%204/Captures/interface_login_connexion.png)
        - À la connexion, un compte absent de l'ordinateur est cherché dans la base en ligne : si le mot de passe correspond, il est copié dans l'appareil (ordinateur comme téléphone)
        </br> </br>
        - ![Chargement à la connexion](../../Documentation/Sprint%204/Captures/interface_login_chargement.png)
        - Nouvel écran de chargement : au démarrage, les comptes de l'appareil sont comparés à ceux de la base en ligne puis après chaque connexion l'appareil reçoit les nouveautés de la base en ligne (sans rien envoyer ni supprimer)
        </br> </br>
        - ![Erreur réseau](../../Documentation/Sprint%204/Captures/interface_erreur_reseau.png)
        - Sans internet l'application démarre quand même et indique pourquoi les données n'ont pas pu être vérifiées : on travaille alors avec les données en local de l'appareil
    </br> </br>
    - Tableau de bord
        - ![Tableau de bord](../../Documentation/Sprint%204/Captures/interface_dashboard_synchro.png)
        - Ajout d'un indicateur de l'état des données sous le bouton « Déconnexion » : 
          - vert (tout est à jour), 
          - orange (des données attendent d'être envoyés), 
          - rouge (la base en ligne contient des données plus récentes), 
          - gris (comparaison impossible).
    </br> </br>
    - Planning des journées
        - ![Planning des journées](../../Documentation/Sprint%204/Captures/interface_planning_synchro.png)
        - Nouveau bouton « Actualiser » : synchronise les journées et les ateliers avec la base en ligne sans avoir à se déconnecter
    </br> </br>
    - Synchronisation avec la base de données
        - ![Gestion de la synchronisation](../../Documentation/Sprint%204/Captures/interface_gestion_synchro.png)
        - Bandeau « Synchroniser les scores » / « Envoyer les comptes » : 
          - vert quand tout est envoyé, 
          - rouge quand des données attendent. 
        - Un bénévole peut maintenant envoyer ses scores lui-même sans attendre une synchronisation complète par l'administrateur
    </br> </br>
        - ![Historique de la synchronisation](../../Documentation/Sprint%204/Captures/interface_historique_synchro.png)
        - L'historique des points (saisies, modifications, disqualifications, avec l'auteur et le motif) est maintenant enregistré en ligne et partagé entre tous les appareils, ordinateurs et téléphones.\
        Une ligne de l'historique ne peut jamais être modifiée ni supprimée
    </br> </br>
        - ![Résultat de la synchronisation](../../Documentation/Sprint%204/Captures/interface_resultat_synchro.png)
        - Un rapport affiche le résultat de la synchronisation (données envoyées, reçues et supprimées)
        - Les données sont enregistrées en local avec un champ `updatedAt` qui n'est pas présent dans la base de données en ligne : il permet de savoir quelle version a la priorité lors de la mise à jour des données à envoyer en cas de doublon
    </br> </br>
    - Classements
        - ![Export Excel du classement](../../Documentation/Sprint%204/Captures/interface_classement_exportExcel.png)
        - Nouvel export des classements en Excel (`.xlsx`) en reprenant les filtres choisis à l'écran (général / hommes / femmes, catégorie)

</br>

---

</br>

- **Présentation de l'application ordinateur sur Linux**

    - Démonstration de l'application sur Linux pour montrer qu'elle fonctionne de la même manière que sur Windows.
    - L'application ordinateur est donc utilisable sur Windows, Mac et Linux.

</br>

*PS : Les fonctionnalités sont identiques sur les différents systèmes d'exploitation, elles n'ont donc pas été présentées une seconde fois*

</br>

---

</br>

- **Présentation de la page web du classement**

    - ![Page web du classement](../../Documentation/Sprint%203/Captures/webpage_classement.png)
    - La page n'a pas changé depuis sa première présentation
    - Disponible à l'adresse [pps-classement.vercel.app](https://pps-classement.vercel.app/)

</br>

---

</br>

- **Présentation de l'application mobile**

    - Démonstration en direct du fonctionnement en partage d'écran du téléphone
    - La démonstration a été faite avec **deux sessions ouvertes sur deux appareils différents** pour mettre en avant la synchronisation : une donnée saisie sur un appareil est envoyée en ligne puis récupérée sur l'autre
    - Page de connexion
        - ![Page de connexion mobile](../../Documentation/Sprint%204/Captures/interface_accueil_mobile.jpg)
        - Le téléphone est relié à la base en ligne dès l'installation : l'adresse et la clé de la base sont intégrées à l'application donc aucune saisie n'est nécessaire
    </br> </br>
    - Tableau de bord
        - ![Tableau de bord mobile](../../Documentation/Sprint%204/Captures/interface_dashboard_synchro_mobile.png)
        - L'accès aux écrans dépend du rôle : la gestion des comptes est réservée à l'administrateur, la synchronisation à l'administrateur et au responsable de l'épreuve.
    </br> </br>
    - Synchronisation avec la base de données
        - ![Résultat de la synchronisation mobile](../../Documentation/Sprint%204/Captures/interface_resultat_synchro_mobile.png)
        - Le bénévole envoie ses scores depuis le bouton de l'écran de saisie des résultats
        - Comme sur ordinateur, le champ local `updatedAt` permet de garder la modification la plus récente en cas de doublon entre les deux appareils

</br>

---

</br>

- **Rappel des technologies utilisées**
    - **Supabase** pour la base de données en ligne
    - **Vercel (VercelApp)** pour l'hébergement de la page web du classement
    - Les « secret variables » (variables d'environnement) de Vercel sont utilisées pour cacher la clé API de la base de données

</br>

---

</br>

- **Prise de note**
    - *L'ajout du score sur la version mobile est trop « lent » : il faut pouvoir ajouter un score plus rapidement. L'état sur le terrain (conditions réelles d'utilisation pendant la compétition) n'a pas été pris en compte*
    - *Les sponsors n'apparaissent plus sur les différentes versions de l'application ordinateur*
    - *L'import des pilotes est supporté en `.xlsx`, mais pas en `.csv`*
    - *Il manque un rafraîchissement rapide (avec synchronisation) pour les épreuves*

- **Fin de projet**
    - Mettre l'ensemble du projet dans le dépôt dédié **mais** retirer toutes les traces de la SAE
    - (Éventuellement) Faire un dépôt personnel / un fork du projet en « blank state » (version vierge)\
    *« c'est votre bébé ce projet » (JMB)*
        - Objectif : qu'une personne puisse par exemple forker ce dépôt vierge et personnaliser l'application pour organiser un tournoi d'autre chose que du parapente, ou simplement l'améliorer.

</br>
</br>

- **À faire / n'a pas encore été implémenté dans ce sprint**
    - "Accélérer" l'ajout du score sur la version mobile en tenant compte de l'utilisation sur le terrain
    - Corriger l'affichage des sponsors sur les différentes versions de l'application ordinateur
    - Ajouter l'import en `.csv` (en plus du `.xlsx` déjà présent)
    - Ajouter un rafraîchissement rapide (avec synchronisation) pour les épreuves
    - Déposer le projet complet dans le dépôt dédié sans aucune trace de la SAE

</br>

</br>

## Participants :

**Jean-Michel Bruel (JMB)**\
**Jean-Marie Rolando** (en visioconférence)\
Ali Adam LABADI\
Jinhai-Andrei FENG\
Erwan PAULOIN\
Alexis PIQUEPÉ