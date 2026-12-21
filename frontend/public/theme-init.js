/* Applies the saved theme before first paint (no flash). External file on purpose: no inline script, so a strict CSP stays possible. */
(function () {
  try {
    var p = localStorage.getItem('bp-tema');
    if (p !== 'claro' && p !== 'oscuro' && p !== 'sistema') p = 'sistema';
    var dark = p === 'oscuro' || (p === 'sistema' && matchMedia('(prefers-color-scheme: dark)').matches);
    var r = document.documentElement;
    r.dataset.tema = dark ? 'oscuro' : 'claro';
    r.dataset.preferencia = p;
  } catch (e) {
    document.documentElement.dataset.tema = 'claro';
  }
})();
