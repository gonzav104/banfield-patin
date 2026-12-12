// Completa lo que haya en su marco. No tiene ninguna acción de envío ni de avance: eso lo hace la persona.
const archivoDe = ({ name, mimeType, base64 }) => new File([Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))], name, { type: mimeType });

chrome.runtime.onMessage.addListener((paquete) => {
  const propio = new URLSearchParams(location.search).get('entry');
  const input = document.querySelector('input[type=file]');
  if (input && paquete.archivos[propio]) { // marco del selector (otro origen)
    const dt = new DataTransfer();
    dt.items.add(archivoDe(paquete.archivos[propio]));
    input.files = dt.files;
    input.dispatchEvent(new Event('change', { bubbles: true }));
    return;
  }
  for (const campo of document.querySelectorAll('main fieldset')) {
    const valor = paquete.respuestas[campo.dataset.entry];
    if (valor === undefined) continue;
    const control = campo.dataset.tipo === 'opcion' ? campo.querySelector(`input[value="${CSS.escape(valor)}"]`) : campo.querySelector('input, select');
    if (campo.dataset.tipo === 'opcion') control.checked = true;
    else control.value = valor;
    control.dispatchEvent(new Event('change', { bubbles: true }));
  }
});
