// Classement en direct — logique de la page.
// Les données viennent de /api/classement (fonction serverless, la clé Supabase n'est jamais dans la page).
// Sections : 1. Configuration · 2. État · 3. Utilitaires · 4. Rendu · 5. Chargement · 6. Évènements

/* ============ 1. Configuration ============ */

const INTERVALLE = 60000; // refresh automatique : 60 secondes

const GENRES = {
  general: { libelle: "Général", valeur: null },
  hommes:  { libelle: "Hommes",  valeur: "homme" },
  femmes:  { libelle: "Femmes",  valeur: "femme" },
};

// Catégories (issue #46) : valeur renvoyée par /api/classement = "POMPIER" ou "OPEN"
const CATEGORIES = {
  toutes:  { libelle: "Toutes catégories", valeur: null },
  pompier: { libelle: "Pompiers",          valeur: "POMPIER" },
  open:    { libelle: "Open",              valeur: "OPEN" },
};

/* ============ 2. État ============ */

let minuteur = null;
let enPause = false;
let enCours = false;
let derniere = 0;        // horodatage de la dernière actualisation réussie
let donnees = null;      // dernière réponse de /api/classement
let vue = "general";     // "general" | "detail"
let genre = "general";
let categorie = "toutes";
let epreuveId = null;

/* ============ 3. Utilitaires ============ */

const $ = (id) => document.getElementById(id);
const nombre = new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 2 });

function echapper(v) {
  return String(v ?? "").replace(/[&<>"']/g, (c) =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

// "Général" et "Toutes catégories" acceptent tout, sinon le genre / la catégorie doit correspondre
function accepte(ligne) {
  const genreVoulu = GENRES[genre].valeur;
  if (genreVoulu && String(ligne.genre || "").trim().toLowerCase() !== genreVoulu) return false;
  const categorieVoulue = CATEGORIES[categorie].valeur;
  if (categorieVoulue && (ligne.categorie || "POMPIER") !== categorieVoulue) return false;
  return true;
}

function badgeCategorie(valeur) {
  return valeur === "OPEN"
    ? '<span class="cat cat-open">Open</span>'
    : '<span class="cat cat-pompier">Pompier</span>';
}

// Score d'une ligne : "total" dans le général, "points" dans le détail d'une épreuve
const scoreDe = (ligne) => Number(ligne.total ?? ligne.points) || 0;

/* ============ 4. Rendu ============ */

// Département, genre et catégorie sous le nom (visible uniquement sur mobile)
function sousNom(l) {
  const infos = [l.departement, l.genre].filter(Boolean).map(echapper).join(" · ");
  const disq = l.disqualifie ? ' <span class="badge-disq">Disqualifié</span>' : "";
  return `<span class="sous-nom"><span class="genre">${infos}</span> ${badgeCategorie(l.categorie)}${disq}</span>`;
}

function marche(l, rang) {
  const couronne = rang === 1 ? '<span class="couronne" aria-hidden="true">👑</span>' : "";
  const disq = l.disqualifie ? ' <span class="badge-disq">Disqualifié</span>' : "";
  return `<article class="marche marche--${rang}">${couronne}` +
    `<span class="medaille" aria-label="${rang}${rang === 1 ? "re" : "e"} place">${rang}</span>` +
    `<div class="marche__corps"><h3 class="marche__nom">${echapper(l.nom)}${disq}</h3>` +
    `<p class="marche__meta">${l.departement ? `<span>${echapper(l.departement)}</span>` : ""}` +
    `<span class="genre">${echapper(l.genre)}</span>${badgeCategorie(l.categorie)}</p></div>` +
    `<div class="marche__score"><div class="marche__points">${nombre.format(scoreDe(l))}</div>` +
    `<div class="marche__unite">points</div></div></article>`;
}

function afficherPodium(lignes) {
  const podium = $("podium");
  podium.innerHTML = lignes.slice(0, 3).map((l, i) => marche(l, i + 1)).join("");
  podium.hidden = lignes.length === 0;
}

function lignesTableau(lignes, max, detail) {
  // Les 3 premiers sont sur le podium : le tableau commence à la 4e place (les rangs restent ceux du filtre)
  return lignes.slice(3).map((l, i) =>
    `<tr><td class="c-rang"><span class="rang">${i + 4}</span></td>` +
    `<td class="c-pilote">${echapper(l.nom)}${sousNom(l)}</td>` +
    `<td class="col-dep">${echapper(l.departement)}</td>` +
    `<td class="col-genre genre">${echapper(l.genre)}</td>` +
    `<td class="col-cat">${badgeCategorie(l.categorie)}</td>` +
    `<td class="num cellule-total"><span class="total-val">${nombre.format(scoreDe(l))}</span>` +
    `<span class="barre-pts"><i style="width:${Math.max(0, Math.min(100, scoreDe(l) / max * 100))}%"></i></span></td>` +
    (detail ? `<td class="col-disq">${l.disqualifie ? '<span class="disq">Oui</span>' : ""}</td>` : "") +
    `</tr>`
  ).join("");
}

function enTete(libelleScore, detail) {
  return "<tr><th class='c-rang'>Rang</th><th class='c-pilote'>Pilote</th>" +
    "<th class='col-dep'>Département</th><th class='col-genre'>Genre</th><th class='col-cat'>Catégorie</th>" +
    `<th class='num'>${libelleScore}</th>` + (detail ? "<th class='col-disq'>Disqualifié</th>" : "") + "</tr>";
}

function afficherGeneral() {
  const lignes = donnees.general.filter(accepte);
  const max = Math.max(1, ...lignes.map(scoreDe));
  $("table-general").querySelector("thead").innerHTML = enTete("Total", false);
  $("table-general").querySelector("tbody").innerHTML = lignesTableau(lignes, max, false);
  afficherPodium(lignes);
  return lignes.length;
}

// Liste déroulante des épreuves :
//  - vue "Classement général" : affiche "Général", grisée et non cliquable
//  - vue "Détail par épreuve"  : liste des épreuves, utilisable normalement
// Elle n'est reconstruite que si son contenu change (sinon elle se refermerait toutes les 60 s pendant que l'on choisit).
function majSelect() {
  const select = $("choix-epreuve");
  const liste = donnees ? donnees.epreuves : [];
  let signature, options;
  if (vue === "general") {
    signature = "general";
    options = '<option value="">Général</option>';
  } else if (!donnees) {
    signature = "chargement";
    options = '<option value="">Chargement…</option>';
  } else if (!liste.length) {
    signature = "vide";
    options = '<option value="">Aucune épreuve</option>';
  } else {
    signature = liste.map((e) => e.id + ":" + e.nom).join("|");
    options = liste.map((e) => `<option value="${e.id}">${echapper(e.nom)}</option>`).join("");
  }
  if (select.dataset.signature !== signature) {
    select.innerHTML = options;
    select.dataset.signature = signature;
  }
  select.disabled = vue === "general" || !liste.length;
  if (!select.disabled) {
    if (!liste.some((e) => e.id === epreuveId)) epreuveId = liste[0].id;
    select.value = String(epreuveId);
  }
}

function afficherDetail() {
  const epreuve = donnees.epreuves.find((e) => e.id === epreuveId);
  if (!epreuve) { afficherPodium([]); return -1; } // aucune épreuve à afficher

  const lignes = epreuve.resultats.filter(accepte);
  const max = Math.max(1, ...lignes.map(scoreDe));
  $("table-detail").querySelector("thead").innerHTML = enTete("Points", true);
  $("table-detail").querySelector("tbody").innerHTML = lignesTableau(lignes, max, true);
  afficherPodium(lignes);
  return lignes.length;
}

function majChiffresCles() {
  $("stat-pilotes").textContent = donnees ? donnees.general.length : "–";
  $("stat-epreuves").textContent = donnees ? donnees.epreuves.length : "–";
  $("stat-maj").textContent = derniere
    ? new Date(derniere).toLocaleTimeString("fr-FR", { hour: "2-digit", minute: "2-digit" })
    : "–";
}

function afficher() {
  // Onglets, filtres et libellés (fonctionne même avant le premier chargement)
  $("onglet-general").setAttribute("aria-selected", vue === "general");
  $("onglet-detail").setAttribute("aria-selected", vue === "detail");
  document.querySelectorAll("[data-genre]").forEach((b) =>
    b.setAttribute("aria-pressed", b.dataset.genre === genre));
  document.querySelectorAll("[data-categorie]").forEach((b) =>
    b.setAttribute("aria-pressed", b.dataset.categorie === categorie));
  majSelect();

  const filtreGenre = genre !== "general";
  const filtreCategorie = categorie !== "toutes";
  const selection = [filtreGenre ? GENRES[genre].libelle : "", filtreCategorie ? CATEGORIES[categorie].libelle : ""]
    .filter(Boolean).join(" · ");
  const note = $("note");
  note.hidden = !filtreGenre && !filtreCategorie;
  note.textContent = note.hidden ? "" :
    `Classement « ${selection} » : les rangs sont recalculés parmi ces pilotes.` +
    (filtreGenre ? " Les pilotes dont le genre n'est pas renseigné n'apparaissent que dans le classement général." : "");

  if (!donnees) return;

  const nb = vue === "general" ? afficherGeneral() : afficherDetail();

  // Le tableau ne montre que les places 4 et suivantes
  $("table-general").hidden = vue !== "general" || !(nb > 3);
  $("table-detail").hidden = vue !== "detail" || !(nb > 3);

  const vide = $("vide");
  vide.hidden = nb > 0;
  if (nb === -1) vide.textContent = "Aucune épreuve n'a son classement affiché pour le moment.";
  else if (nb === 0) vide.textContent = genre === "general" && categorie === "toutes"
    ? "Aucun résultat pour le moment."
    : "Aucun pilote dans ce classement.";

  majChiffresCles();
}

function majStatut() {
  if (!derniere) return;
  $("maj").textContent = "Dernière actualisation : " + new Date(derniere).toLocaleTimeString("fr-FR") +
    " · refresh auto " + (enPause ? "en pause" : "toutes les " + INTERVALLE / 1000 + " s");
  $("direct").classList.toggle("pause", enPause);
  $("direct").textContent = enPause ? "En pause" : "En direct";
}

/* ============ 5. Chargement ============ */

async function charger() {
  if (enCours) return;
  enCours = true;
  try {
    // La clé Supabase n'est PAS ici : elle reste dans la fonction serveur /api/classement
    const r = await fetch("/api/classement", { cache: "no-store" });
    let data;
    try { data = await r.json(); }
    catch (e) { throw new Error("réponse invalide du serveur (la fonction /api/classement est-elle déployée ?)"); }
    if (!r.ok) throw new Error(data.erreur || "Erreur " + r.status);

    donnees = data;
    derniere = Date.now();
    $("erreur").hidden = true;
    afficher();
    majStatut();
  } catch (e) {
    // On garde les dernières données affichées : une coupure réseau ne vide pas la page
    $("erreur").textContent = "Impossible de charger le classement : " + e.message;
    $("erreur").hidden = false;
    if (!donnees) $("vide").textContent = "Aucune donnée à afficher.";
  } finally {
    enCours = false;
  }
}

function demarrerAuto() {
  clearInterval(minuteur);
  minuteur = setInterval(() => { if (!document.hidden) charger(); }, INTERVALLE);
}

/* ============ 6. Évènements ============ */

// Onglet masqué = pas de requêtes ; au retour on rafraîchit si les données ont plus de 60 s
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && !enPause && Date.now() - derniere > INTERVALLE) charger();
});

$("btn-actualiser").addEventListener("click", () => {
  charger();
  if (!enPause) demarrerAuto(); // repart pour 60 s pleines
});

function majBoutonPause() {
  const libelle = enPause ? "Reprendre le refresh auto" : "Mettre en pause le refresh auto";
  $("btn-pause").textContent = enPause ? "▶" : "⏸";
  $("btn-pause").title = libelle;
  $("btn-pause").setAttribute("aria-label", libelle);
}

$("btn-pause").addEventListener("click", () => {
  enPause = !enPause;
  if (enPause) {
    clearInterval(minuteur);
  } else {
    charger();
    demarrerAuto();
  }
  majBoutonPause();
  majStatut();
});

$("onglet-general").addEventListener("click", () => { vue = "general"; afficher(); });
$("onglet-detail").addEventListener("click", () => { vue = "detail"; afficher(); });
document.querySelectorAll("[data-genre]").forEach((b) =>
  b.addEventListener("click", () => { genre = b.dataset.genre; afficher(); }));
document.querySelectorAll("[data-categorie]").forEach((b) =>
  b.addEventListener("click", () => { categorie = b.dataset.categorie; afficher(); }));
$("choix-epreuve").addEventListener("change", (e) => { epreuveId = Number(e.target.value); afficher(); });

function majBoutonTheme() {
  const sombre = document.documentElement.dataset.theme === "dark";
  $("btn-theme").textContent = sombre ? "☀" : "☾";
  $("btn-theme").title = sombre ? "Passer en mode clair" : "Passer en mode sombre";
}
$("btn-theme").addEventListener("click", () => {
  const t = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
  document.documentElement.dataset.theme = t;
  try { localStorage.setItem("theme", t); } catch (e) {}
  majBoutonTheme();
});

/* ============ Démarrage ============ */

majBoutonTheme();
afficher();
charger();
demarrerAuto();
