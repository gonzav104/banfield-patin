// El paquete de datos llega a la extensión (en el producto lo pediría la app autenticada) y se reparte a cada marco de la pestaña.
globalThis.completar = async (paquete) => {
  const [pestana] = await chrome.tabs.query({ active: true });
  await chrome.tabs.sendMessage(pestana.id, paquete);
};
