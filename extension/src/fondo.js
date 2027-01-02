// Coordina las pestañas. No guarda nada en disco: la entrega vive en memoria (storage.session) mientras dura el envío, y los
// documentos no se guardan nunca: se piden al panel abierto cada vez, y el sistema vuelve a validar y auditar cada pedido.
/* global BANFIELD, chrome */
importScripts('config.js');
const ENLACE = /^https:\/\/docs\.google\.com\/forms\/d\/e\/([\w-]{20,100})\/viewform$/;
const VIGENCIA_MS = 30 * 60 * 1000;
const PLAZO_DOCUMENTO_MS = 60_000;
const esperas = new Map();
const marcos = new Map();
// Pestañas detenidas, anotadas al llegar el mensaje: un pedido en curso lo ve antes de seguir.
const detenidas = new Set();

const clave = (pestana) => `formulario-${pestana}`;
const pausa = (ms) => new Promise((listo) => setTimeout(listo, ms));
const guardar = (pestana, registro) => chrome.storage.session.set({ [clave(pestana)]: registro });
const olvidar = (pestana) => chrome.storage.session.remove(clave(pestana));
const registros = async () => Object.entries(await chrome.storage.session.get(null)).filter(([k]) => k.startsWith('formulario-'));
// Sin datos personales: queda la relación con el panel, para poder avisar un «Enviar» aunque los datos ya se hayan borrado.
const sinDatos = (registro) => ({ ...registro, entrega: null, corriendo: false });

// Envíos en los que ya se pulsó «Enviar» desde este navegador (solo sus identificadores): no se vuelven a completar.
const enviados = async () => (await chrome.storage.local.get('enviados')).enviados ?? [];
const recordarEnviado = async (envioId) => chrome.storage.local.set({ enviados: [...new Set([...await enviados(), envioId])].slice(-200) });

/** Borra los datos vencidos aunque la pestaña no vuelva a hablar. */
async function vencer() {
  for (const [k, registro] of await registros()) {
    if (registro.entrega && Date.now() > registro.vence) await chrome.storage.session.set({ [k]: sinDatos(registro) });
  }
}

/** El registro de la pestaña, solo si sigue en el formulario que abrió el panel. */
async function registroDe(remitente) {
  const pestana = remitente.tab?.id;
  if (pestana === undefined) return null;
  await vencer();
  const registro = (await chrome.storage.session.get(clave(pestana)))[clave(pestana)];
  if (!registro) return null;
  let ruta = '';
  try { ruta = new URL(remitente.url ?? '').pathname; } catch { return null; }
  return new RegExp(`^/forms/(u/\\d+/)?d/e/${registro.formId}/`).test(ruta) ? registro : null;
}

/** La actividad mantiene vivos los datos; la inactividad los borra. */
async function tocar(pestana, registro, cambios = {}) {
  await guardar(pestana, { ...registro, ...cambios, vence: registro.entrega ? Date.now() + VIGENCIA_MS : 0 });
}

const PLAZO_DE_CARGA_MS = 10_000;

/**
 * Resuelve cuando la pestaña terminó de cargar (o ya no existe). Navegar una pestaña recién creada mientras su página en blanco
 * todavía carga puede cerrar Chromium con una violación de segmento («Page crashed» en las pruebas). Si el aviso de carga no
 * llega, sigue pasado el plazo: el panel está esperando la respuesta.
 */
function cargada(pestana) {
  return new Promise((listo) => {
    let plazo;
    const terminar = () => {
      clearTimeout(plazo);
      chrome.tabs.onUpdated.removeListener(alCambiar);
      chrome.tabs.onRemoved.removeListener(alCerrar);
      listo();
    };
    const alCambiar = (id, cambios) => { if (id === pestana && cambios.status === 'complete') terminar(); };
    const alCerrar = (id) => { if (id === pestana) terminar(); };
    chrome.tabs.onUpdated.addListener(alCambiar);
    chrome.tabs.onRemoved.addListener(alCerrar);
    plazo = setTimeout(terminar, PLAZO_DE_CARGA_MS);
    // Puede haber terminado antes de escuchar: se consulta después de suscribirse.
    chrome.tabs.get(pestana).then((actual) => { if (actual.status === 'complete') terminar(); }, terminar);
  });
}

async function abrir(entrega, panel) {
  const id = ENLACE.exec(entrega?.formulario?.enlace ?? '')?.[1];
  if (!id || id !== entrega.formulario.id || !Array.isArray(entrega.paginas)) return { ok: false, mensaje: 'Entrega no válida.' };
  if ((await enviados()).includes(entrega.envioId)) {
    return { ok: false, enviado: true, mensaje: 'En este navegador ya se pulsó «Enviar» para este envío: no se vuelve a completar.' };
  }
  // Un envío se completa en una sola pestaña: las anteriores pierden los datos.
  for (const [k, previo] of await registros()) {
    if (previo.envioId === entrega.envioId) await chrome.storage.session.set({ [k]: sinDatos(previo) });
  }
  const pestana = await chrome.tabs.create({ url: 'about:blank' });
  await guardar(pestana.id, {
    panel, envioId: entrega.envioId, formId: id, entrega, corriendo: false, avances: {}, vence: Date.now() + VIGENCIA_MS,
  });
  await chrome.alarms.create('vencer', { periodInMinutes: 1 });
  await cargada(pestana.id);
  await chrome.tabs.update(pestana.id, { url: entrega.formulario.enlace });
  return { ok: true };
}

async function documentoDelPanel(registro, documentoId) {
  const pedido = crypto.randomUUID();
  const respuesta = new Promise((listo) => {
    esperas.set(pedido, listo);
    setTimeout(() => listo({ error: 'El panel no respondió.' }), PLAZO_DOCUMENTO_MS);
  });
  try {
    await chrome.tabs.sendMessage(registro.panel, {
      tipo: 'pedir-documento', pedido, envioId: registro.entrega.envioId, documentoId,
    });
  } catch {
    esperas.delete(pedido);
    return { error: 'La pantalla del panel ya no está abierta. Volvé a abrir la presentación.' };
  }
  const documento = await respuesta;
  esperas.delete(pedido);
  return documento;
}

/** El único selector de archivos a la vista en la pestaña, o nulo. */
async function selectorAbierto(pestana) {
  marcos.set(pestana, []);
  try { await chrome.tabs.sendMessage(pestana, { tipo: 'describir-marcos' }); } catch { /* todavía no hay selector */ }
  await pausa(500);
  const visibles = marcos.get(pestana).filter((m) => m.visible);
  const conCampo = visibles.filter((m) => m.camposDeArchivo > 0);
  const candidatos = conCampo.length ? conCampo : visibles;
  return candidatos.length === 1 ? candidatos[0] : null;
}

async function adjuntar(remitente, documentoId, intento) {
  const pestana = remitente.tab.id;
  const registro = await registroDe(remitente);
  // Solo documentos que figuran en la entrega de esta pestaña.
  if (!registro?.entrega?.paginas.some((p) => p.preguntas.some((q) => q.documentoId === documentoId))) {
    return { ok: false, mensaje: 'Este documento no es parte del envío' };
  }
  const detenido = { ok: false, mensaje: 'Detenido' };
  const selector = await selectorAbierto(pestana);
  if (detenidas.has(pestana)) return detenido;
  // Un selector recién abierto puede no tener todavía su campo de archivo: se le da tiempo antes de usar el arrastre.
  if (!selector || (selector.camposDeArchivo === 0 && intento < 4)) return { ok: false, sinSelector: true };
  const documento = await documentoDelPanel(registro, documentoId);
  if (documento.error) return { ok: false, mensaje: documento.error };
  // Ya descargado, pero si se detuvo entretanto no se entrega a Google.
  if (detenidas.has(pestana)) return detenido;
  const extension = { 'application/pdf': 'pdf', 'image/png': 'png', 'image/jpeg': 'jpg' }[documento.mime];
  if (!extension) return { ok: false, mensaje: 'Tipo de archivo no admitido' };
  try {
    // El nombre identifica el documento: así se comprueba qué quedó adjunto en cada pregunta.
    return await chrome.tabs.sendMessage(pestana, {
      tipo: 'adjuntar',
      documento: { nombre: `banfield-${documentoId.slice(0, 8)}.${extension}`, mime: documento.mime, base64: documento.base64 },
    }, { frameId: selector.frameId });
  } catch {
    return { ok: false, mensaje: 'El selector de archivos se cerró' };
  }
}

async function atender(mensaje, remitente) {
  if (mensaje.tipo === 'marcha') {
    if (mensaje.corriendo) detenidas.delete(remitente.tab.id);
    else detenidas.add(remitente.tab.id);
  }
  if (mensaje.tipo === 'abrir') return abrir(mensaje.entrega, remitente.tab.id);
  if (mensaje.tipo === 'documento') return esperas.get(mensaje.documento.pedido)?.(mensaje.documento) ?? null;
  if (mensaje.tipo === 'marco') return marcos.get(remitente.tab.id)?.push({ frameId: remitente.frameId, ...mensaje.informe }) ?? null;
  // Solo identificadores: el panel los usa para recuperar un aviso perdido.
  if (mensaje.tipo === 'enviados') return new URL(remitente.url).origin === BANFIELD.panel ? enviados() : [];
  const registro = await registroDe(remitente);
  if (!registro) return null;
  const pestana = remitente.tab.id;
  if (mensaje.tipo === 'estado') {
    return { entrega: registro.entrega, corriendo: registro.corriendo, avances: registro.avances };
  }
  if (mensaje.tipo === 'marcha') {
    const corriendo = mensaje.corriendo && Boolean(registro.entrega);
    return tocar(pestana, registro, mensaje.reiniciar ? { corriendo, avances: {} } : { corriendo });
  }
  if (mensaje.tipo === 'avance') {
    const avances = { ...registro.avances, [mensaje.pagina]: (registro.avances[mensaje.pagina] ?? 0) + 1 };
    return tocar(pestana, registro, { avances });
  }
  if (mensaje.tipo === 'selector-abierto') return { abierto: Boolean(await selectorAbierto(pestana)) };
  if (mensaje.tipo === 'adjuntar') {
    await tocar(pestana, registro);
    return adjuntar(remitente, mensaje.documentoId, mensaje.intento);
  }
  if (mensaje.tipo === 'envio-iniciado') {
    // Se pulsó «Enviar»: desde acá el resultado es incierto hasta que ADMIN lo confirme, y no se vuelve a completar.
    await recordarEnviado(registro.envioId);
    // Ninguna pestaña de ese envío conserva datos, para que no se pueda completar y enviar otra vez.
    for (const [k, otro] of await registros()) {
      if (otro.envioId === registro.envioId) await chrome.storage.session.set({ [k]: sinDatos(otro) });
    }
    try {
      await chrome.tabs.sendMessage(registro.panel, { tipo: 'envio-iniciado', envioId: registro.envioId });
    } catch { /* el panel se cerró: se le informa cuando intente abrirlo otra vez */ }
  }
  return null;
}

chrome.runtime.onMessage.addListener((mensaje, remitente, responder) => {
  if (remitente.id !== chrome.runtime.id) return false;
  atender(mensaje, remitente).then(responder, () => responder({ ok: false, mensaje: 'La extensión no pudo completar la acción' }));
  return true;
});
chrome.tabs.onRemoved.addListener(olvidar);
chrome.alarms.onAlarm.addListener(vencer);
