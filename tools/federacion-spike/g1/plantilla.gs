// Ejecutar «crearFormulariosDePrueba» una vez; después de convertir los marcadores a carga de archivos, «verificarFormularios».
// Los formularios se crean SIN PUBLICAR. No envían ni leen respuestas.

const PROPIEDAD = 'G1_FORMULARIOS';
const CONFIRMACION = 'PRUEBA registrada. No se envió nada a ninguna federación.';

function crearFormulariosDePrueba() {
  const propiedades = PropertiesService.getScriptProperties();
  if (propiedades.getProperty(PROPIEDAD)) {
    throw new Error('Los formularios ya fueron creados. Usá «verificarFormularios» o borrá la propiedad ' + PROPIEDAD + '.');
  }
  const creados = {};
  FORMULARIOS.forEach(function (definicion) {
    const formulario = crear_(definicion);
    creados[definicion.nombre] = formulario.getId();
    console.log(definicion.nombre + ' (sin publicar): ' + formulario.getEditUrl());
  });
  propiedades.setProperty(PROPIEDAD, JSON.stringify(creados));
}

function crear_(definicion) {
  const formulario = FormApp.create(definicion.nombre, false);
  formulario.setTitle(definicion.nombre)
    .setDescription(definicion.descripcion)
    .setCollectEmail(false)
    .setAllowResponseEdits(false)
    .setLimitOneResponsePerUser(false)
    .setShowLinkToRespondAgain(false)
    .setPublishingSummary(false)
    .setConfirmationMessage(CONFIRMACION);

  // Primera pasada: todos los elementos en orden. Segunda: opciones, que necesitan las secciones ya creadas.
  const porId = {};
  definicion.items.forEach(function (item) {
    let creado;
    if (item.tipo === 'seccion') creado = formulario.addPageBreakItem();
    else if (item.tipo === 'opcion') creado = formulario.addMultipleChoiceItem();
    else if (item.tipo === 'lista') creado = formulario.addListItem();
    else if (item.tipo === 'fecha') creado = formulario.addDateItem().setIncludesYear(true);
    else if (item.tipo === 'parrafo') creado = formulario.addParagraphTextItem();
    else creado = formulario.addTextItem(); // texto, y marcador de cada carga de archivos
    creado.setTitle(item.titulo);
    if (item.ayuda) creado.setHelpText(item.ayuda);
    if (item.tipo !== 'seccion') creado.setRequired(item.obligatoria);
    if (item.validacion === 'numero') creado.setValidation(FormApp.createTextValidation().requireNumber().build());
    if (item.validacion === 'email') creado.setValidation(FormApp.createTextValidation().requireTextIsEmail().build());
    porId[item.id] = creado;
  });

  definicion.items.forEach(function (item) {
    if (!item.opciones) return;
    const pregunta = porId[item.id];
    if (!item.opciones.some(function (o) { return o.salto !== undefined; })) {
      pregunta.setChoiceValues(item.opciones.map(function (o) { return o.rotulo; }));
      return;
    }
    pregunta.setChoices(item.opciones.map(function (o) {
      if (o.salto === 'enviar') return pregunta.createChoice(o.rotulo, FormApp.PageNavigationType.SUBMIT);
      if (o.salto === 'continuar') return pregunta.createChoice(o.rotulo, FormApp.PageNavigationType.CONTINUE);
      return pregunta.createChoice(o.rotulo, porId[o.salto]);
    }));
  });
  return formulario;
}

const TIPOS_GOOGLE = {
  texto: 'TEXT', parrafo: 'PARAGRAPH_TEXT', opcion: 'MULTIPLE_CHOICE', lista: 'LIST', fecha: 'DATE',
  seccion: 'PAGE_BREAK', archivo: 'FILE_UPLOAD',
};

/** Compara cada copia con la definición y escribe las diferencias. No puede leer la obligatoriedad de las cargas. */
function verificarFormularios() {
  const ids = JSON.parse(PropertiesService.getScriptProperties().getProperty(PROPIEDAD) || '{}');
  let total = 0;
  FORMULARIOS.forEach(function (definicion) {
    if (!ids[definicion.nombre]) throw new Error('Falta crear ' + definicion.nombre);
    const diferencias = comparar_(definicion, FormApp.openById(ids[definicion.nombre]));
    total += diferencias.length;
    console.log(definicion.nombre + ': ' + (diferencias.length ? diferencias.join('\n  - ') : 'sin diferencias'));
  });
  return total;
}

function comparar_(definicion, formulario) {
  const reales = formulario.getItems();
  const titulos = {};
  definicion.items.forEach(function (i) { titulos[i.id] = i.titulo; });
  const diferencias = [];
  if (reales.length !== definicion.items.length) {
    diferencias.push('cantidad de elementos: esperados ' + definicion.items.length + ', hay ' + reales.length);
  }
  definicion.items.forEach(function (item, n) {
    const real = reales[n];
    const donde = 'posición ' + (n + 1) + ' «' + item.titulo + '»';
    if (!real) return diferencias.push(donde + ': no está');
    const tipo = String(real.getType());
    if (real.getTitle() !== item.titulo) diferencias.push(donde + ': título «' + real.getTitle() + '»');
    if (tipo !== TIPOS_GOOGLE[item.tipo]) return diferencias.push(donde + ': tipo ' + tipo + ', esperado ' + TIPOS_GOOGLE[item.tipo]);
    if (item.tipo === 'seccion' || item.tipo === 'archivo') return;
    const metodo = { texto: 'asTextItem', parrafo: 'asParagraphTextItem', opcion: 'asMultipleChoiceItem', lista: 'asListItem', fecha: 'asDateItem' }[item.tipo];
    const pregunta = real[metodo]();
    if (pregunta.isRequired() !== item.obligatoria) diferencias.push(donde + ': obligatoriedad distinta');
    if (!item.opciones) return;
    const navega = item.opciones.some(function (o) { return o.salto !== undefined; });
    const esperadas = item.opciones.map(function (o) {
      if (!navega) return o.rotulo;
      return o.rotulo + ' > ' + (o.salto === 'enviar' ? 'SUBMIT' : o.salto === 'continuar' ? 'CONTINUE' : titulos[o.salto]);
    });
    const actuales = pregunta.getChoices().map(function (c) {
      if (!navega) return c.getValue();
      const destino = c.getGotoPage();
      return c.getValue() + ' > ' + (destino ? destino.getTitle() : String(c.getPageNavigationType()));
    });
    if (JSON.stringify(esperadas) !== JSON.stringify(actuales)) diferencias.push(donde + ': opciones o saltos distintos');
  });
  return diferencias;
}
