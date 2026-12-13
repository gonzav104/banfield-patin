/* global G1, chrome */
const salida = document.querySelector('#salida');
const selector = document.querySelector('#caso');
for (const caso of Object.keys(G1.casos)) selector.add(new Option(caso, caso));

const { version } = chrome.runtime.getManifest();
const mostrar = (resultado) => { salida.value = JSON.stringify({ version, ...(resultado ?? { ok: false, mensaje: 'Sin respuesta: la pestaña no es un formulario de prueba. Recargala.' }) }, null, 2); };
const pestanaActiva = async () => (await chrome.tabs.query({ active: true, currentWindow: true }))[0];

async function enviar(pestana, mensaje, opciones) {
  try { return await chrome.tabs.sendMessage(pestana.id, mensaje, opciones); } catch { return null; }
}

/** Pregunta a todos los marcos del selector y junta lo que responden, con el identificador de cada uno. */
async function marcosDelSelector(pestana) {
  const marcos = [];
  const recibir = (mensaje, remitente) => {
    if (mensaje.accion === 'marco' && remitente.tab?.id === pestana.id) marcos.push({ frameId: remitente.frameId, ...mensaje.informe });
  };
  chrome.runtime.onMessage.addListener(recibir);
  await enviar(pestana, { accion: 'describir-marcos' });
  await new Promise((listo) => setTimeout(listo, 700));
  chrome.runtime.onMessage.removeListener(recibir);
  return marcos;
}

document.querySelector('#completar').addEventListener('click', async () => mostrar(await enviar(await pestanaActiva(), { accion: 'completar', caso: selector.value }, { frameId: 0 })));

document.querySelector('#diagnosticar').addEventListener('click', async () => {
  const pestana = await pestanaActiva();
  const principal = await enviar(pestana, { accion: 'diagnosticar' }, { frameId: 0 });
  mostrar(principal && { ...principal, marcos: await marcosDelSelector(pestana) });
});

document.querySelector('#adjuntar').addEventListener('click', async () => {
  const pestana = await pestanaActiva();
  const pendiente = await enviar(pestana, { accion: 'archivo-pendiente' }, { frameId: 0 });
  if (!pendiente?.documento) return mostrar({ ok: false, mensaje: 'Primero pulsá «Agregar archivo» en la pregunta del formulario.' });
  const marcos = await marcosDelSelector(pestana);
  const visibles = marcos.filter((m) => m.visible);
  const conCampo = visibles.filter((m) => m.camposDeArchivo > 0);
  const candidatos = conCampo.length ? conCampo : visibles;
  const informe = { pregunta: pendiente.titulo, marcos };
  if (candidatos.length !== 1) {
    return mostrar({ ok: false, mensaje: marcos.length === 0 ? 'La extensión no está en el selector: dejalo abierto, o recargá la extensión y la página.'
      : 'No hay un único selector a la vista: cerralos, recargá la página y abrí uno solo.', ...informe });
  }
  const resultado = await enviar(pestana, { accion: 'adjuntar', documento: pendiente.documento }, { frameId: candidatos[0].frameId });
  return mostrar({ ...(resultado ?? { ok: false, mensaje: 'El selector no respondió.' }), ...informe });
});
