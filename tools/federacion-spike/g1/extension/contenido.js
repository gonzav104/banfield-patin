// Prototipo experimental G1. Completa SOLO la página visible de un formulario TEST_. No avanza, no envía y no toca la sesión:
// los únicos clics posibles son sobre opciones (radio, lista y opción). Si la página no coincide con lo esperado, no escribe nada.
/* global G1 */
(() => {
  const limpio = (t) => (t ?? '').replace(/\s+/g, ' ').replace(/\s*\*\s*$/, '').trim();
  const visible = (el) => el.getClientRects().length > 0;
  const ARCHIVO = /(agregar|añadir) archivo|add file/i;

  function preguntas() {
    return [...document.querySelectorAll('[role="listitem"]')]
      .filter((el) => !el.parentElement.closest('[role="listitem"]') && visible(el))
      .map((el) => ({ el, titulo: limpio(el.querySelector('[role="heading"]')?.textContent), tipo: tipoDe(el) }))
      .filter((p) => p.titulo && p.tipo !== 'sin-control');
  }

  function tipoDe(el) {
    if ([...el.querySelectorAll('[role="button"], button')].some((b) => ARCHIVO.test(`${b.getAttribute('aria-label') ?? ''} ${b.textContent}`))
      || el.querySelector('a[href*="drive.google.com"], [aria-label*="Quitar archivo"], [aria-label*="Remove file"]')) return 'archivo';
    if (el.querySelector('[role="radio"]')) return 'opcion';
    if (el.querySelector('[role="listbox"]')) return 'lista';
    if (el.querySelector('input[type="date"]')) return 'fecha';
    if (el.querySelector('textarea')) return 'parrafo';
    if (el.querySelector('input[type="text"], input[type="email"], input[type="number"]')) return 'texto';
    return 'sin-control';
  }

  const formulario = () => G1.formularios.find((f) => document.title.includes(f.nombre));

  function secciones(definicion) {
    const todas = [[]];
    for (const item of definicion.items) {
      if (item.tipo === 'seccion') todas.push([]);
      else todas.at(-1).push(item);
    }
    return todas;
  }

  /** La sección cuyas preguntas, títulos, orden y tipos son EXACTAMENTE los visibles. */
  function reconocer(definicion, visibles) {
    const firma = (lista) => JSON.stringify(lista.map((p) => [limpio(p.titulo), p.tipo]));
    return secciones(definicion).find((s) => firma(s) === firma(visibles));
  }

  function escribir(el, valor) {
    const prototipo = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    el.focus();
    Object.getOwnPropertyDescriptor(prototipo, 'value').set.call(el, valor);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    el.blur();
    return el.value === valor;
  }

  const pausa = () => new Promise((listo) => setTimeout(listo, 400));
  const opcionDe = (raiz, rol, valor) => [...raiz.querySelectorAll(`[role="${rol}"]`)]
    .find((o) => (o.getAttribute('data-value') ?? limpio(o.getAttribute('aria-label') ?? o.textContent)) === valor);

  async function aplicar({ el, tipo }, valor) {
    if (tipo === 'opcion') {
      const radio = opcionDe(el, 'radio', valor);
      radio?.click();
      await pausa();
      return radio?.getAttribute('aria-checked') === 'true';
    }
    if (tipo === 'lista') {
      el.querySelector('[role="listbox"]').click();
      await pausa();
      // Al abrirse, Google puede mostrar las opciones fuera del elemento de la pregunta: se toma la visible.
      const opcion = [...document.querySelectorAll('[role="option"]')].filter(visible)
        .find((o) => o.getAttribute('data-value') === valor);
      opcion?.click();
      await pausa();
      return el.querySelector('[role="option"][aria-selected="true"]')?.getAttribute('data-value') === valor;
    }
    return escribir(el.querySelector('textarea, input:not([type="hidden"])'), valor);
  }

  async function completar(caso) {
    const definicion = formulario();
    if (!definicion) return { ok: false, mensaje: 'Esta pestaña no es un formulario de prueba TEST_AG.' };
    const visibles = preguntas();
    const seccion = reconocer(definicion, visibles);
    if (!seccion) {
      return { ok: false, mensaje: 'La página no coincide con la estructura esperada: no se escribió nada.', diagnostico: diagnosticar() };
    }
    const valores = G1.casos[caso]?.[definicion.nombre];
    if (!valores) return { ok: false, mensaje: 'El caso elegido no corresponde a este formulario.' };
    const aplicados = [], sinAplicar = [], archivos = [];
    for (const [n, item] of seccion.entries()) {
      if (item.tipo === 'archivo') { archivos.push(item.titulo); continue; }
      const valor = valores[item.titulo];
      if (valor === undefined) continue;
      (await aplicar(visibles[n], valor) ? aplicados : sinAplicar).push(item.titulo);
    }
    return { ok: sinAplicar.length === 0, mensaje: 'Revisá la página. Vos decidís cuándo avanzar o enviar.', aplicados, sinAplicar, archivos };
  }

  // Recuerda en qué pregunta se pulsó «Agregar archivo», para saber qué documento adjuntar en el selector.
  let ultima = null;
  // El foco cubre además a quien abre el selector con el teclado, para no quedarse con la pregunta anterior.
  const recordar = (e) => {
    const pregunta = preguntas().find((p) => p.tipo === 'archivo' && p.el.contains(e.target));
    if (pregunta) ultima = pregunta.titulo;
  };
  document.addEventListener('click', recordar, true);
  document.addEventListener('focusin', recordar, true);

  /** Solo estructura: nunca valores escritos, cuenta, ni parámetros de las direcciones. */
  function diagnosticar() {
    return {
      formulario: formulario()?.nombre ?? null,
      preguntas: preguntas().map((p) => ({ titulo: p.titulo, tipo: p.tipo })),
      elementos: document.querySelectorAll('[role="listitem"]').length,
      marcos: [...document.querySelectorAll('iframe')].map((f) => {
        try { const u = new URL(f.src); return u.origin + u.pathname; } catch { return '(sin dirección)'; }
      }),
    };
  }

  function atender(mensaje) {
    if (mensaje.accion === 'completar') return completar(mensaje.caso);
    if (mensaje.accion === 'diagnosticar') return Promise.resolve({ ok: true, diagnostico: diagnosticar() });
    if (mensaje.accion === 'archivo-pendiente') {
      // Fuera de una copia TEST_ no se entrega ningún documento, aunque la extensión se hubiera construido con otro enlace.
      return Promise.resolve({ titulo: ultima, documento: formulario() ? G1.documentos[ultima] ?? null : null });
    }
    return null;
  }

  globalThis.G1Contenido = { atender };
  globalThis.chrome?.runtime?.onMessage.addListener((mensaje, _remitente, responder) => {
    const pendiente = atender(mensaje);
    if (!pendiente) return false;
    pendiente.then(responder, (error) => responder({ ok: false, mensaje: String(error) }));
    return true;
  });
})();
