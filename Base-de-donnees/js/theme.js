// Thème clair / sombre : lu avant l'affichage de la page pour éviter un flash.
(function () {
  let theme = null;
  try { theme = localStorage.getItem("theme"); } catch (e) {}
  if (!theme) theme = matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
  document.documentElement.dataset.theme = theme;
})();
