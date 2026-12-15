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


