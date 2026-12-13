// Construye la extensión FUERA del repositorio, limitada a dos copias de prueba.
// Uso: node g1/extension/construir.mjs <directorio-destino> <enlace-TEST-padron> <enlace-TEST-apto>
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { pdf } from '../generar-documentos.mjs';
import { formularios } from '../generar-script.mjs';

const oficiales = ['padron', 'apto'].map((f) => JSON.parse(readFileSync(new URL(`../../contratos/${f}-2026.contrato.json`, import.meta.url), 'utf8')))
  .map((c) => c.formId).filter(Boolean)
  .concat(['padron', 'apto'].map((f) => JSON.parse(readFileSync(new URL(`../../perfiles/${f}-2026.json`, import.meta.url), 'utf8')).formId));

/** Solo enlaces de respuesta de Google Forms que no sean los oficiales conocidos. */
export function idDe(enlace) {
  const id = /^https:\/\/docs\.google\.com\/forms\/d\/e\/([\w-]{20,})\/viewform(\?.*)?$/.exec(enlace ?? '')?.[1];
  if (!id) throw new Error('Usá el enlace para responder: https://docs.google.com/forms/d/e/…/viewform (no el de edición ni forms.gle).');
  if (oficiales.includes(id)) throw new Error('Ese es el formulario oficial: el prototipo solo admite copias de prueba.');
  return id;
}

const DOCUMENTOS = {
  'CERTIFICADO DE SOLICITUD DE LICENCIA - FEDERACION DE PATIN RIOPLATENSE': 'solicitud-licencia',
  'FOTO FRENTE DEL DNI': 'dni-deportista-frente', 'FOTO DORSO DNI': 'dni-deportista-dorso',
  'CERTIFICADO MEDICO': 'certificado-medico', 'CERTIFICADO WADA': 'certificado-wada',
  'Foto frente DNI de la Madre': 'dni-madre-frente', 'Foto dorso DNI de la Madre': 'dni-madre-dorso',
  'Foto frente DNI del Padre': 'dni-padre-frente', 'Foto dorso DNI del Padre': 'dni-padre-dorso',
};

export function casos() {
  const CLUB = 'Club Social y Deportivo Banfield San Pedro';
  const padron = (nacimiento, medico, wada, menor, licencia = 'Federativa') => ({
    CLUB, FUNCION: 'Atleta', 'TIPO LICENCIA': licencia, APELLIDOS: 'Prueba', NOMBRES: 'Atleta Uno', DNI: '00000001', CUIL: '20000000019',
    'FECHA DE NACIMIENTO': nacimiento, NACIONALIDAD: 'Ficticia', DOMICILIO: 'Calle Ficticia 123', LOCALIDAD: 'Localidad Prueba',
    PARTIDO: 'Partido Prueba', 'CODIGO POSTAL': '0000', 'CORREO ELECTRONICO': 'atleta.prueba@example.com',
    'TELEFONO DE CONTACTO': '0000000000', DEPORTE: 'Velocidad', 'TIENE CERTIFICADO MEDICO?': medico,
    'FECHA EMISION CERTIFICADO MEDICO': '2026-01-15', 'APELLIDO Y NOMBRE DEL MEDICO': 'Profesional Ficticio',
    'NUMERO DE MATRICULA DEL MEDICO': '00000', 'TIENE CERTIFICADO WADA?': wada, 'FECHA EMISION CERTIFICADO WADA': '2026-01-15',
    'Es menor?': menor, 'Apellido y Nombre de la Madre': 'Prueba Madre', 'Número de DNI de la Madre': '00000002',
    'Apellido y Nombre del Padre': 'Prueba Padre', 'Número de DNI del Padre': '00000003',
  });
  const apto = (empadronado) => ({
    DNI: '00000001', APELLIDOS: 'Prueba', NOMBRES: 'Atleta Uno', Club: CLUB, 'Atleta empadronado?': empadronado,
    'FECHA EMISION CERTIFICADO MEDICO': '2026-01-15', 'APELLIDO Y NOMBRE DEL MEDICO': 'Profesional Ficticio',
    'NUMERO DE MATRICULA DEL MEDICO': '00000',
  });
  const P = 'TEST_AG_Padron_2026', A = 'TEST_AG_AptosFisicos2026';
  return {
    'P1 menor con todo': { [P]: padron('2016-01-01', 'Sí', 'Sí', 'Sí') },
    'P2 mayor sin certificado ni WADA': { [P]: padron('2000-01-01', 'No', 'No', 'No') },
    'P3 solo seguro': { [P]: padron('2000-01-01', 'No', 'No', 'No', 'Solo Seguro') },
    'P4 certificado sin WADA': { [P]: padron('2000-01-01', 'Sí', 'No', 'No') },
    'P5 WADA sin certificado': { [P]: padron('2000-01-01', 'No', 'Sí', 'No') },
    'A1 atleta empadronado': { [A]: apto('Sí') },
    'A2 no empadronado': { [A]: apto('No') },
  };
}

export function datos() {
  const documentos = Object.fromEntries(Object.entries(DOCUMENTOS).map(([titulo, nombre]) =>
    [titulo, { nombre: `PRUEBA-${nombre}.pdf`, base64: pdf(nombre).toString('base64') }]));
  return `globalThis.G1 = ${JSON.stringify({ formularios: formularios(), casos: casos(), documentos })};\n`;
}

export function manifiesto(ids) {
  const paginas = ids.map((id) => `https://docs.google.com/forms/d/e/${id}/*`);
  // Sin barra antes del asterisco: el selector real está en «/picker?…», que «/picker/*» no alcanza.
  const selectores = ['https://docs.google.com/picker*', 'https://drive.google.com/picker*'];
  return {
    manifest_version: 3,
    name: 'Prototipo G1 (copias de prueba)',
    version: '0.0.2',
    host_permissions: [...paginas, ...selectores],
    content_scripts: [
      { matches: paginas, js: ['datos.js', 'contenido.js'] },
      { matches: selectores, js: ['selector.js'], all_frames: true, match_about_blank: true },
    ],
    action: { default_popup: 'popup.html' },
  };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const [destinoCrudo, ...enlaces] = process.argv.slice(2);
  const repositorio = resolve(fileURLToPath(import.meta.url), '../../../../..');
  const destino = destinoCrudo && resolve(destinoCrudo);
  if (!destino || enlaces.length !== 2 || !relative(repositorio, destino).startsWith('..')) {
    console.error('Uso: construir.mjs <directorio fuera del repositorio> <enlace TEST padrón> <enlace TEST apto>');
    process.exit(1);
  }
  const ids = enlaces.map(idDe);
  mkdirSync(destino, { recursive: true });
  for (const archivo of ['contenido.js', 'selector.js', 'popup.html', 'popup.js']) {
    copyFileSync(new URL(archivo, import.meta.url), join(destino, archivo));
  }
  writeFileSync(join(destino, 'datos.js'), datos());
  writeFileSync(join(destino, 'manifest.json'), JSON.stringify(manifiesto(ids), null, 2));
  console.log(`Extensión construida en ${destino}`);
}
