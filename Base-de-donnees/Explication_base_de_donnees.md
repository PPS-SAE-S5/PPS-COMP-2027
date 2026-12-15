# PPS Championnat --- Explication de la base de données


Chaque table et chaque colonne : ce qu'elles contiennent et à quoi elles
servent.

> **À qui s'adresse ce document ?** À toute personne qui veut comprendre
> où sont rangées les informations de l'application : l'association, les
> enseignants et les futurs développeurs.
>
> Les parties 1 et 2 sont accessibles sans connaissance technique. La
> partie 3 constitue la référence détaillée table par table.

---

## Table des matières
- [1. Vue d'ensemble](#1-vue-densemble)
- [2. Comment les tables sont liées](#2-comment-les-tables-sont-liées)
- [3. Référence table par table](#3-référence-table-par-table)
- [4. La base en ligne (Supabase)](#4-la-base-en-ligne-supabase)
- [5. Valeurs possibles](#5-valeurs-possibles)

---

### Où sont les données ?
* **Sur le téléphone / PC :** Une base SQLite, gérée par la bibliothèque **Room**. Elle contient **11 tables**. C'est elle que l'application lit et écrit en permanence : **tout fonctionne donc sans Internet**.
* **En ligne :** Une base **Supabase (PostgreSQL)**, partagée avec la version PC et les autres téléphones. Elle sert à échanger les données entre appareils.

La synchronisation copie des informations entre les deux bases, à la demande (écran *« Synchronisation en ligne »* ou bouton de l'écran de saisie).


### Quelques mots utiles

| Mot | Signification |
| :--- | :--- |
| **Table** | Un tableau de la base : une table par type d'information (les pilotes, les épreuves…). Chaque ligne est un élément (un pilote, une épreuve…). |
| **Colonne** | Une information d'une ligne : le nom d'un pilote, le poids, la date… |
| **id** | Numéro interne attribué automatiquement à chaque ligne (`1`, `2`, `3`…). Il sert aux liens entre tables. Il n'a pas de sens pour l'utilisateur. |
| **Clé étrangère** | Une colonne qui contient l'`id` d'une ligne d'une autre table. Exemple : la colonne `piloteId` d'un résultat dit *« ce résultat appartient au pilote numéro 12 »*. |
| **Suppression en cascade** | Quand on supprime une ligne, les lignes qui en dépendent sont supprimées avec elle (exemple : supprimer un pilote supprime ses résultats). |
| **Unique** | Deux lignes ne peuvent pas avoir la même valeur dans cette colonne (exemple : deux pilotes ne peuvent pas avoir le même numéro de licence). |
| **Facultatif (NULL)** | La colonne peut rester vide. |
| **uuid** | Identifiant universel d'une ligne (une longue suite de lettres et de chiffres). Contrairement à l'`id`, il est identique sur tous les appareils : c'est lui qui permet de reconnaître la même épreuve sur deux téléphones. |
| **updatedAt** | Date et heure de la dernière modification (en millisecondes depuis 1970). La synchronisation s'en sert pour savoir quelle version est la plus récente. |

