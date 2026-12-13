// Puente entre la pantalla del panel y la extensión. Solo corre en el origen del panel y solo escucha a la propia página.
/* global BANFIELD, chrome */
(() => {
  const CANAL = 'banfield-federacion';
  if (location.origin !== BANFIELD.panel) return;
  const alPanel = (mensaje) => window.postMessage({ canal: CANAL, de: 'extension', ...mensaje }, BANFIELD.panel);

  window.addEventListener('message', async (evento) => {
    const mensaje = evento.data;
    if (evento.source !== window || evento.origin !== BANFIELD.panel || mensaje?.canal !== CANAL || mensaje.de !== 'panel') return;
    if (mensaje.tipo === 'hola') {
      alPanel({ tipo: 'presente', version: chrome.runtime.getManifest().version });
      // Un aviso de «Enviar» que no llegó (panel cerrado o en otra pantalla) se repite; el panel toma solo el suyo.
      const enviados = await chrome.runtime.sendMessage({ tipo: 'enviados' });
      for (const envioId of Array.isArray(enviados) ? enviados : []) alPanel({ tipo: 'envio-iniciado', envioId });
      return undefined;
    }
    if (mensaje.tipo === 'abrir') {
      let resultado;
      try {
        resultado = await chrome.runtime.sendMessage({ tipo: 'abrir', entrega: mensaje.entrega });
      } catch {
        // La extensión se recargó o actualizó con el panel abierto.
        resultado = { ok: false, mensaje: 'La extensión se actualizó: recargá esta página.' };
      }
      alPanel({ tipo: 'abierto', envioId: mensaje.entrega?.envioId, ...resultado });
    }
    if (mensaje.tipo === 'documento') chrome.runtime.sendMessage({ tipo: 'documento', documento: mensaje });
    return undefined;
  });

  chrome.runtime.onMessage.addListener((mensaje) => {
    if (mensaje.tipo === 'pedir-documento' || mensaje.tipo === 'envio-iniciado') alPanel(mensaje);
    return false;
  });
  alPanel({ tipo: 'presente', version: chrome.runtime.getManifest().version });
})();
