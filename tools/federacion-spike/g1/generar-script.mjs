// Genera g1/CrearFormulariosDePrueba.gs a partir de los fixtures de la Fase 2. Uso: node g1/generar-script.mjs
// La estructura sale SOLO del fixture; lo único que se cambia son los textos que vinculan el formulario a la federación real.
import { readFileSync, writeFileSync } from 'node:fs';

const TIPOS = { 0: 'texto', 1: 'parrafo', 2: 'opcion', 3: 'lista', 8: 'seccion', 9: 'fecha', 13: 'archivo' };
// Validaciones de Google Forms presentes en los fixtures: [1,9] «es un número»; [2,102] «es un correo».
const VALIDACIONES = { '1,9': 'numero', '2,102': 'email' };
const CLUB_SUSTITUTO = 'Club no listado (PRUEBA)';
const AVISO = 'FORMULARIO DE PRUEBA. No es un formulario oficial ni está vinculado a ninguna federación. '
  + 'Usar solo datos y archivos ficticios.';

export function limpiar(texto) {
  return (texto ?? '')
    .replace(/https?:\/\/\S+/g, '[enlace omitido en la prueba]')
    .replace(/[\w.+-]+@[\w-]+(\.[\w-]+)+/g, '[correo omitido en la prueba]')
    .replace(/Asociación Gaucha( de Patinaje)?/g, CLUB_SUSTITUTO)
    .replace(/[ \t]+\n/g, '\n')
    .trim();
}

export function describir(nombre, fixture) {
  const esquema = JSON.parse(readFileSync(new URL(`../fixtures/${fixture}.esquema.json`, import.meta.url), 'utf8'));
  const items = esquema.items.map(([id, titulo, ayuda, tipo, entradas]) => {
    if (!(tipo in TIPOS)) throw new Error(`Tipo de pregunta no contemplado (${tipo}) en ${fixture}: ${titulo}`);
    const item = { id, tipo: TIPOS[tipo], titulo, ayuda: limpiar(ayuda) };
    if (item.tipo === 'seccion') return item;
    const [, opciones, obligatoria, , validacion] = entradas[0];
    item.obligatoria = obligatoria === 1;
    if (validacion) {
      item.validacion = VALIDACIONES[validacion[0].slice(0, 2).join(',')];
      if (!item.validacion) throw new Error(`Validación no contemplada en ${fixture}: ${titulo}`);
    }
    if (opciones) {
      item.opciones = opciones.map(([rotulo, , destino]) => ({
        rotulo: limpiar(rotulo),
        // -2 continúa, -3 envía; un número es la sección de destino. Sin valor, la opción no navega.
        ...(destino == null ? {} : { salto: destino === -2 ? 'continuar' : destino === -3 ? 'enviar' : destino }),
      }));
    }
    return item;
  });
  return { nombre, descripcion: AVISO, items };
}

export const formularios = () => [
  describir('TEST_AG_Padron_2026', 'padron-2026'),
  describir('TEST_AG_AptosFisicos2026', 'apto-2026'),
];

export function generar() {
  const cuerpo = readFileSync(new URL('./plantilla.gs', import.meta.url), 'utf8');
  return '// ARCHIVO GENERADO por g1/generar-script.mjs desde fixtures/*.esquema.json. No editar a mano.\n'
    + `const FORMULARIOS = ${JSON.stringify(formularios(), null, 1)};\n\n${cuerpo}`;
}

if (import.meta.url === `file://${process.argv[1]}`) {
  writeFileSync(new URL('./CrearFormulariosDePrueba.gs', import.meta.url), generar());
}
