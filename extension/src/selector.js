// Corre dentro del selector de archivos de Google. Describe su marco cuando se le pregunta y entrega el documento que la
// extensión le pasa. Usa solo eventos comunes de la página: si no alcanzan, se informa y no se intenta otra cosa.
/* global chrome */
(() => {
  let visible = true;
  // Ve si el marco está a la vista aun siendo de otro origen (un selector anterior puede seguir oculto en la página).
  new IntersectionObserver((entradas) => { visible = entradas.at(-1).isIntersecting; }).observe(document.documentElement);

  /** Busca también dentro de los «shadow root» abiertos. */
  function buscar(selector, raiz = document) {
    return [...raiz.querySelectorAll(selector),
      ...[...raiz.querySelectorAll('*')].filter((el) => el.shadowRoot).flatMap((el) => buscar(selector, el.shadowRoot))];
  }

  function archivo({ nombre, mime, base64 }) {
    const datos = new DataTransfer();
    datos.items.add(new File([Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))], nombre, { type: mime }));
    return datos;
  }

  function adjuntar(documento) {
    const campos = buscar('input[type="file"]');
    if (campos.length === 1) {
      campos[0].files = archivo(documento).files;
      campos[0].dispatchEvent(new Event('input', { bubbles: true }));
      campos[0].dispatchEvent(new Event('change', { bubbles: true }));
      return { ok: true };
    }
    if (campos.length > 1) return { ok: false, mensaje: 'El selector tiene varios campos de archivo: no se eligió ninguno' };
    // Sin campo: se suelta el archivo como lo haría quien lo arrastra. Solo cuenta si la página toma el evento.
    const dataTransfer = archivo(documento);
    const destino = document.elementFromPoint(innerWidth / 2, innerHeight / 2) ?? document.body;
    const soltar = (tipo) => destino.dispatchEvent(new DragEvent(tipo, { bubbles: true, cancelable: true, composed: true, dataTransfer }));
    soltar('dragenter');
    soltar('dragover');
    return soltar('drop') ? { ok: false, mensaje: 'El selector no tomó el archivo' } : { ok: true };
  }

  chrome.runtime.onMessage.addListener((mensaje, _remitente, responder) => {
    // Cada selector informa por su cuenta: una sola respuesta directa solo alcanzaría a uno.
    if (mensaje.tipo === 'describir-marcos') {
      chrome.runtime.sendMessage({ tipo: 'marco', informe: {
        visible: visible && innerWidth > 0 && innerHeight > 0, camposDeArchivo: buscar('input[type="file"]').length,
      } });
    }
    if (mensaje.tipo === 'adjuntar') responder(adjuntar(mensaje.documento));
    return false;
  });
})();
