// Prototipo de evaluación del ejecutor "preparar -> revisar -> confirmar". SOLO contra el formulario sintético (se niega a otro
// destino). No es la solución productiva: el registro de envíos vive en memoria para mostrar la máquina de estados.
import { createHash } from 'node:crypto';
import { normalizar, huella } from '../src/esquema/normalizar.mjs';
import { comparar, exigirCompatible } from '../src/esquema/comparar.mjs';
import { esquemaDe } from './formulario-sintetico.mjs';

export class Detenido extends Error {
  constructor(codigo) { super(codigo); this.codigo = codigo; }
}

export function registroDeEnvios() {
  const envios = new Map();
  return {
    estado: (clave) => envios.get(clave) ?? null,
    tomar(clave) { if (['ENVIANDO', 'INCIERTO', 'CONFIRMADO'].includes(envios.get(clave))) throw new Detenido(`ENVIO_${envios.get(clave)}`); envios.set(clave, 'ENVIANDO'); },
    cerrar(clave, estado) { envios.set(clave, estado); },
  };
}

/** Completa hasta ANTES de enviar. `respuestas`: entry -> texto; `archivos`: entry -> {name, mimeType, buffer}. */
export async function preparar(page, url, formulario, respuestas, archivos) {
  if (new URL(url).hostname !== '127.0.0.1') throw new Detenido('SOLO_FORMULARIO_SINTETICO');
  await page.goto(url);
  const crudo = await page.evaluate(() => window.FB_PUBLIC_LOAD_DATA_ ?? null);
  if (!crudo) throw new Detenido('SESION_REQUIERE_INTERVENCION'); // nunca se intenta iniciar sesión
  const base = normalizar(esquemaDe(formulario));
  try { exigirCompatible(comparar(base, normalizar(crudo))); } catch { throw new Detenido('FORMULARIO_CAMBIADO'); }
  const completado = {};
  for (let paso = 0; paso <= base.secciones.length; paso += 1) {
    for (const campo of await page.locator('main fieldset').all()) {
      const entry = await campo.getAttribute('data-entry');
      const tipo = await campo.getAttribute('data-tipo');
      if (tipo === 'archivo') {
        const archivo = archivos[entry];
        if (!archivo) continue;
        await campo.frameLocator('iframe').locator('input[type=file]').setInputFiles(archivo);
        await campo.getByText(`Archivo adjunto: ${archivo.name}`).waitFor();
        completado[entry] = createHash('sha256').update(archivo.buffer).digest('hex');
        continue;
      }
      const valor = respuestas[entry];
      if (valor === undefined) continue;
      if (tipo === 'opcion') await campo.getByRole('radio', { name: valor, exact: true }).check();
      else if (tipo === 'lista') await campo.locator('select').selectOption({ label: valor });
      else await campo.locator('input').fill(valor);
      completado[entry] = valor;
    }
    const boton = page.locator('main button');
    if ((await boton.textContent()) === 'Enviar') {
      // La huella ata la confirmación al PAQUETE preparado, no a la pantalla: una edición posterior en el formulario no se detecta.
      // En la arquitectura propuesta quien envía es ADMIN, mirando el formulario.
      return { huellaFormulario: huella(base), resumen: createHash('sha256').update(JSON.stringify(Object.entries(completado).sort())).digest('hex'), completado };
    }
    let faltan = null;
    const aviso = async (d) => { faltan = d.message(); await d.dismiss(); };
    page.on('dialog', aviso);
    await boton.click();
    page.off('dialog', aviso);
    if (faltan) throw new Detenido('CAMPOS_OBLIGATORIOS_SIN_DATO');
  }
  throw new Detenido('RUTA_NO_TERMINA');
}

/** El único clic de envío: exige la confirmación de ADMIN sobre la misma preparación y nunca reintenta. */
export async function confirmar(page, registro, clave, preparacion, resumenRevisado) {
  if (preparacion.resumen !== resumenRevisado) throw new Detenido('CONFIRMACION_NO_CORRESPONDE');
  registro.tomar(clave);
  await page.getByRole('button', { name: 'Enviar' }).click();
  const confirmado = await page.getByRole('status').filter({ hasText: 'Se registró tu respuesta' }).waitFor({ timeout: 4000 }).then(() => true, () => false);
  registro.cerrar(clave, confirmado ? 'CONFIRMADO' : 'INCIERTO'); // INCIERTO lo resuelve una persona: nunca se reenvía solo
  return registro.estado(clave);
}
