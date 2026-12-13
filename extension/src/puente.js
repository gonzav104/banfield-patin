// Puente entre la pantalla del panel y la extensión. Solo corre en el origen del panel y solo escucha a la propia página.
/* global BANFIELD, chrome */
(() => {
  const CANAL = 'banfield-federacion';
  if (location.origin !== BANFIELD.panel) return;
  const alPanel = (mensaje) => window.postMessage({ canal: CANAL, de: 'extension', ...mensaje }, BANFIELD.panel);

  window.addEventListener('message', async (evento) => {
    const mensaje = evento.data;
    if (evento.source !== window || evento.origin !== BANFIELD.panel || mensaje?.canal !== CANAL || mensaje.de !== 'panel') return;
    if (mensaje.tipo === 'hola') return alPanel({ tipo: 'presente', version: chrome.runtime.getManifest().version });
    if (mensaje.tipo === 'abrir') alPanel({ tipo: 'abierto', ...(await chrome.runtime.sendMessage({ tipo: 'abrir', entrega: mensaje.entrega })) });
    if (mensaje.tipo === 'documento') chrome.runtime.sendMessage({ tipo: 'documento', documento: mensaje });
    return undefined;
  });

  chrome.runtime.onMessage.addListener((mensaje) => {
    if (mensaje.tipo === 'pedir-documento' || mensaje.tipo === 'envio-iniciado') alPanel(mensaje);
    return false;
  });
  alPanel({ tipo: 'presente', version: chrome.runtime.getManifest().version });
})();
