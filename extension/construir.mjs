// Construye la extensión para un panel. Uso: node construir.mjs <directorio-destino> <origen-del-panel>
import { copyFileSync, mkdirSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const VERSION = '1.0.1';
const GUIONES = ['puente.js', 'fondo.js', 'formulario.js', 'selector.js'];

/** Origen exacto del panel: HTTPS, o HTTP solo en la propia computadora. */
export function origenDe(texto) {
  let url;
  try { url = new URL(texto); } catch { throw new Error('Indicá el origen del panel, por ejemplo https://panel.ejemplo.org'); }
  const local = url.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(url.hostname);
  if (url.protocol !== 'https:' && !local) throw new Error('El panel debe usar HTTPS (HTTP solo en localhost).');
  if (url.pathname !== '/' || url.search || url.hash || url.username) throw new Error('Indicá solo el origen, sin ruta.');
  return url.origin;
}

export function manifiesto(panel) {
  const url = new URL(panel);
  // Los patrones de Chrome no admiten puerto; el puente comprueba además el origen exacto.
  const paginaPanel = `${url.protocol}//${url.hostname}/*`;
  // Incluye «/forms/u/N/d/e/…», la forma que usa Google con varias cuentas abiertas.
  const formularios = 'https://docs.google.com/forms/*';
  // Sin barra antes del asterisco: el selector real está en «/picker?…», que «/picker/*» no alcanza.
  const selectores = ['https://docs.google.com/picker*', 'https://drive.google.com/picker*'];
  return {
    manifest_version: 3,
    name: 'Banfield — formularios federativos',
    version: VERSION,
    description: 'Completa los formularios de la federación con los datos revisados en el sistema Banfield. No envía.',
    minimum_chrome_version: '116',
    permissions: ['alarms', 'storage'],
    host_permissions: [paginaPanel, formularios, ...selectores],
    background: { service_worker: 'fondo.js' },
    content_scripts: [
      { matches: [paginaPanel], js: ['config.js', 'puente.js'] },
      { matches: [formularios], js: ['formulario.js'] },
      { matches: selectores, js: ['selector.js'], all_frames: true, match_about_blank: true },
    ],
  };
}

export function construir(destino, panel) {
  const origen = origenDe(panel);
  mkdirSync(destino, { recursive: true });
  for (const guion of GUIONES) copyFileSync(new URL(`src/${guion}`, import.meta.url), join(destino, guion));
  writeFileSync(join(destino, 'config.js'), `globalThis.BANFIELD = ${JSON.stringify({ panel: origen })};\n`);
  writeFileSync(join(destino, 'manifest.json'), JSON.stringify(manifiesto(origen), null, 2));
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [destino, panel] = process.argv.slice(2);
  try {
    if (!destino || !panel) throw new Error('Uso: node construir.mjs <directorio-destino> <origen-del-panel>');
    construir(resolve(destino), panel);
    console.log(`Extensión construida en ${resolve(destino)}`);
  } catch (error) {
    console.error(error.message);
    process.exit(1);
  }
}
