// Corre dentro del selector de archivos de Google. Describe su marco cuando se le pregunta y entrega el documento sintético
// cuando la persona pulsa «Adjuntar». Usa solo eventos comunes de la página: si no alcanzan, se informa y no se intenta otra cosa.
(() => {
  let visible = true;
  // Ve si el marco está a la vista aun siendo de otro origen (un selector anterior puede seguir oculto en la página).
  new IntersectionObserver((entradas) => { visible = entradas.at(-1).isIntersecting; }).observe(document.documentElement);

  const direccion = (url) => { try { const u = new URL(url); return u.origin + u.pathname; } catch { return '(sin dirección)'; } };

  /** Busca también dentro de los «shadow root» abiertos. */
  function buscar(selector, raiz = document) {
    return [...raiz.querySelectorAll(selector),
      ...[...raiz.querySelectorAll('*')].filter((el) => el.shadowRoot).flatMap((el) => buscar(selector, el.shadowRoot))];
  }

  /** Solo estructura: sin parámetros en las direcciones y sin textos que puedan identificar una cuenta. */
  function describir() {
    return {
      marco: direccion(location.href),
      visible: visible && innerWidth > 0 && innerHeight > 0,
      camposDeArchivo: buscar('input[type="file"]').length,
      botones: buscar('[role="button"], button, [role="tab"]').map((b) => b.textContent.replace(/\s+/g, ' ').trim())
        .filter((t) => t && t.length < 60 && !t.includes('@')).slice(0, 12),
      marcosInternos: buscar('iframe').map((f) => direccion(f.src)),
    };
  }

  function archivo({ nombre, base64 }) {
    const datos = new DataTransfer();
    datos.items.add(new File([Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))], nombre, { type: 'application/pdf' }));
    return datos;
  }

  function adjuntar({ documento }) {
    const campos = buscar('input[type="file"]');
    if (campos.length === 1) {
      campos[0].files = archivo(documento).files;
      campos[0].dispatchEvent(new Event('input', { bubbles: true }));
      campos[0].dispatchEvent(new Event('change', { bubbles: true }));
      return { ok: true, mecanismo: 'campo de archivo', mensaje: 'Documento entregado. Comprobá que quedó adjunto en la pregunta.' };
    }
    if (campos.length > 1) return { ok: false, mensaje: 'El selector tiene varios campos de archivo: no se eligió ninguno.' };
    // Sin campo: se suelta el archivo como lo haría quien lo arrastra. Solo cuenta si la página toma el evento.
    const dataTransfer = archivo(documento);
    const destino = document.elementFromPoint(innerWidth / 2, innerHeight / 2) ?? document.body;
    const soltar = (tipo) => destino.dispatchEvent(new DragEvent(tipo, { bubbles: true, cancelable: true, composed: true, dataTransfer }));
    soltar('dragenter');
    soltar('dragover');
    return soltar('drop')
      ? { ok: false, mensaje: 'No hay campo de archivo y la zona no tomó el arrastre: no se adjuntó nada.' }
      : { ok: true, mecanismo: 'arrastre', mensaje: 'La página tomó el arrastre. Comprobá que quedó adjunto en la pregunta.' };
  }

  globalThis.G1Selector = { adjuntar, describir };
  globalThis.chrome?.runtime?.onMessage.addListener((mensaje, _remitente, responder) => {
    // Cada selector informa por su cuenta: una sola respuesta directa solo alcanzaría a uno.
    if (mensaje.accion === 'describir-marcos') chrome.runtime.sendMessage({ accion: 'marco', informe: describir() });
    if (mensaje.accion === 'adjuntar') responder(adjuntar(mensaje));
    return false;
  });
})();
