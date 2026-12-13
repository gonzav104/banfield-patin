import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';
import { pdf } from '../g1/generar-documentos.mjs';
import { formularios, generar } from '../g1/generar-script.mjs';

const script = readFileSync(new URL('../g1/CrearFormulariosDePrueba.gs', import.meta.url), 'utf8');

/** Doble mínimo de FormApp: solo los métodos que usa el script. */
function entorno() {
  const creados = [];
  const propiedades = new Map();
  const navegacion = { SUBMIT: 'SUBMIT', CONTINUE: 'CONTINUE' };
  const item = (tipo) => {
    const estado = { tipo, titulo: '', ayuda: '', obligatoria: false, opciones: [] };
    const self = {
      estado,
      getType: () => estado.tipo,
      getTitle: () => estado.titulo,
      setTitle: (t) => ((estado.titulo = t), self),
      setHelpText: (t) => ((estado.ayuda = t), self),
      setRequired: (v) => ((estado.obligatoria = v), self),
      isRequired: () => estado.obligatoria,
      setValidation: (v) => ((estado.validacion = v), self),
      setIncludesYear: (v) => ((estado.conAnio = v), self),
      setChoiceValues: (v) => ((estado.opciones = v.map((valor) => self.createChoice(valor))), self),
      setChoices: (v) => ((estado.opciones = v), self),
      createChoice: (valor, destino) => ({
        getValue: () => valor,
        getGotoPage: () => (typeof destino === 'object' ? destino : null),
        getPageNavigationType: () => (typeof destino === 'string' ? destino : null),
      }),
      getChoices: () => estado.opciones,
    };
    for (const m of ['asTextItem', 'asParagraphTextItem', 'asMultipleChoiceItem', 'asListItem', 'asDateItem']) self[m] = () => self;
    return self;
  };
  const FormApp = {
    PageNavigationType: navegacion,
    create(nombre, publicado) {
      const items = [];
      const agregar = (tipo) => () => (items.push(item(tipo)), items.at(-1));
      const formulario = {
        nombre, publicado, items,
        getId: () => nombre,
        getEditUrl: () => `editar/${nombre}`,
        getItems: () => items,
        addTextItem: agregar('TEXT'),
        addParagraphTextItem: agregar('PARAGRAPH_TEXT'),
        addMultipleChoiceItem: agregar('MULTIPLE_CHOICE'),
        addListItem: agregar('LIST'),
        addDateItem: agregar('DATE'),
        addPageBreakItem: agregar('PAGE_BREAK'),
      };
      for (const m of ['setTitle', 'setDescription', 'setCollectEmail', 'setAllowResponseEdits', 'setLimitOneResponsePerUser',
        'setShowLinkToRespondAgain', 'setPublishingSummary', 'setConfirmationMessage']) formulario[m] = () => formulario;
      creados.push(formulario);
      return formulario;
    },
    openById: (id) => creados.find((f) => f.getId() === id),
    createTextValidation() {
      let regla;
      const b = { requireNumber: () => ((regla = 'numero'), b), requireTextIsEmail: () => ((regla = 'email'), b), build: () => regla };
      return b;
    },
  };
  const contexto = vm.createContext({
    FormApp,
    PropertiesService: { getScriptProperties: () => ({ getProperty: (k) => propiedades.get(k), setProperty: (k, v) => propiedades.set(k, v) }) },
    console: { log() {} },
  });
  vm.runInContext(script, contexto);
  return { contexto, creados };
}

const marcarCargas = (creados) => formularios().forEach((definicion, f) => definicion.items.forEach((item, n) => {
  if (item.tipo === 'archivo') creados[f].items[n].estado.tipo = 'FILE_UPLOAD';
}));

test('el script versionado es exactamente el que sale de los fixtures', () => {
  assert.equal(script, generar());
});

test('no menciona la federación real, correos ni enlaces', () => {
  assert.doesNotMatch(script, /gaucha|patinajegaucha|https?:|forms\.gle|@[\w-]+\.(org|com)/i);
});

test('crea dos formularios sin publicar, con el orden, las cargas y los saltos acreditados', () => {
  const { contexto, creados } = entorno();
  contexto.crearFormulariosDePrueba();
  assert.deepEqual(creados.map((f) => [f.nombre, f.publicado, f.items.length]), [
    ['TEST_AG_Padron_2026', false, 42], ['TEST_AG_AptosFisicos2026', false, 10],
  ]);
  const [padron, apto] = formularios();
  assert.deepEqual(padron.items.filter((i) => i.tipo === 'archivo').map((i) => i.obligatoria), [false, true, true, true, true, true, true, true, true]);
  assert.equal(apto.items.filter((i) => i.tipo === 'archivo').length, 1);
  const saltos = (f, titulo) => {
    const items = creados[f].items;
    const pares = items.find((i) => i.estado.titulo === titulo).getChoices()
      .map((c) => [c.getValue(), c.getGotoPage()?.getTitle() ?? c.getPageNavigationType()]);
    return JSON.parse(JSON.stringify(pares)); // los arreglos vienen de otro contexto de ejecución
  };
  assert.deepEqual(saltos(0, 'TIENE CERTIFICADO MEDICO?'), [['Sí', 'Certificado Medico'], ['No', 'Certificado WADA']]);
  assert.deepEqual(saltos(0, 'TIENE CERTIFICADO WADA?'), [['Sí', 'Subir certificado WADA'], ['No', 'Menores de Edad']]);
  assert.deepEqual(saltos(0, 'Es menor?'), [['Sí', 'Datos Padres'], ['No', 'SUBMIT']]);
  assert.deepEqual(saltos(1, 'Atleta empadronado?'), [['Sí', 'CONTINUE'], ['No', 'SUBMIT']]);
});

test('la verificación señala los marcadores sin convertir y detecta un cambio posterior', () => {
  const { contexto, creados } = entorno();
  contexto.crearFormulariosDePrueba();
  assert.equal(contexto.verificarFormularios(), 10);
  marcarCargas(creados);
  assert.equal(contexto.verificarFormularios(), 0);
  creados[0].items.find((i) => i.estado.titulo === 'DNI').setRequired(false);
  assert.equal(contexto.verificarFormularios(), 1);
  assert.throws(() => contexto.crearFormulariosDePrueba(), /ya fueron creados/);
});

test('los documentos sintéticos son PDF marcados como prueba', () => {
  const documento = pdf('certificado-wada').toString('latin1');
  assert.match(documento, /^%PDF-1\.4[\s\S]*DOCUMENTO SINTETICO DE PRUEBA[\s\S]*%%EOF\n$/);
  const inicioXref = Number(documento.match(/startxref\n(\d+)/)[1]);
  assert.equal(documento.slice(inicioXref, inicioXref + 4), 'xref');
});
