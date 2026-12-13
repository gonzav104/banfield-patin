// ARCHIVO GENERADO por g1/generar-script.mjs desde fixtures/*.esquema.json. No editar a mano.
const FORMULARIOS = [
 {
  "nombre": "TEST_AG_Padron_2026",
  "descripcion": "FORMULARIO DE PRUEBA. No es un formulario oficial ni está vinculado a ninguna federación. Usar solo datos y archivos ficticios.",
  "items": [
   {
    "id": 425296573,
    "tipo": "lista",
    "titulo": "CLUB",
    "ayuda": "Si su club  no se encuentra en el listado seleccione \"Club no listado (PRUEBA)\" y luego informe esta situación a [correo omitido en la prueba]",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Alianza Colón"
     },
     {
      "rotulo": "Asociación Civil Campana Sobre Ruedas"
     },
     {
      "rotulo": "Club no listado (PRUEBA)"
     },
     {
      "rotulo": "Campana sobre Ruedas"
     },
     {
      "rotulo": "Cebras de Pergamino"
     },
     {
      "rotulo": "Club Atlético 9 de Julio"
     },
     {
      "rotulo": "Club Atlético Argentino Rojas"
     },
     {
      "rotulo": "Club Atlético El Fortín"
     },
     {
      "rotulo": "Club Atlético Jorge Newbery"
     },
     {
      "rotulo": "Club Atlético Porteño de Chacabuco"
     },
     {
      "rotulo": "Club Atlético y Social Dudignac"
     },
     {
      "rotulo": "Club Deportivo Argentino"
     },
     {
      "rotulo": "Club Social y Deportivo Banfield San Pedro"
     },
     {
      "rotulo": "Club Social y Deportivo Independiente de Mones Cazón"
     },
     {
      "rotulo": "Escuela de Rollers Baradero"
     },
     {
      "rotulo": "Huincaló de San Pedro"
     },
     {
      "rotulo": "Juventud de Belgrano"
     },
     {
      "rotulo": "Loop Escuela de Patín Artístico"
     },
     {
      "rotulo": "Mercedes B"
     },
     {
      "rotulo": "Paraná FC San Pedro"
     },
     {
      "rotulo": "Patiencantos"
     },
     {
      "rotulo": "Patín Artístico Bragado"
     },
     {
      "rotulo": "Patín Carrera Junín"
     },
     {
      "rotulo": "Patín Visión"
     },
     {
      "rotulo": "Sociedad de Fomento 12 de Octubre"
     },
     {
      "rotulo": "Sprint Junín"
     },
     {
      "rotulo": "Viamonte Fútbol Club"
     },
     {
      "rotulo": "Villa Dalmine"
     }
    ]
   },
   {
    "id": 342672130,
    "tipo": "lista",
    "titulo": "FUNCION",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Atleta"
     },
     {
      "rotulo": "Técnico"
     },
     {
      "rotulo": "Juez"
     },
     {
      "rotulo": "Dirigente"
     }
    ]
   },
   {
    "id": 192798947,
    "tipo": "lista",
    "titulo": "TIPO LICENCIA",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Solo Seguro"
     },
     {
      "rotulo": "Regional"
     },
     {
      "rotulo": "Federativa"
     },
     {
      "rotulo": "Promocional"
     },
     {
      "rotulo": "Nacional"
     }
    ]
   },
   {
    "id": 1689381875,
    "tipo": "archivo",
    "titulo": "CERTIFICADO DE SOLICITUD DE LICENCIA - FEDERACION DE PATIN RIOPLATENSE",
    "ayuda": "Lo deben subir únicamente los ATLETAS que solicitaron licencia: Federativa, Promocional ó Nacional.\nSi no dispone del mismo, puede descargarlo desde este link\n[enlace omitido en la prueba]",
    "obligatoria": false
   },
   {
    "id": 1158872914,
    "tipo": "texto",
    "titulo": "APELLIDOS",
    "ayuda": "Tal como se visualiza en el DNI",
    "obligatoria": true
   },
   {
    "id": 1513568491,
    "tipo": "texto",
    "titulo": "NOMBRES",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1792616973,
    "tipo": "texto",
    "titulo": "DNI",
    "ayuda": "",
    "obligatoria": true,
    "validacion": "numero"
   },
   {
    "id": 1376105594,
    "tipo": "texto",
    "titulo": "CUIL",
    "ayuda": "Tal como se visualiza en el dorso del DNI",
    "obligatoria": true
   },
   {
    "id": 1171914331,
    "tipo": "archivo",
    "titulo": "FOTO FRENTE DEL DNI",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   },
   {
    "id": 1406190868,
    "tipo": "archivo",
    "titulo": "FOTO DORSO DNI",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   },
   {
    "id": 1873879615,
    "tipo": "fecha",
    "titulo": "FECHA DE NACIMIENTO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1655509674,
    "tipo": "texto",
    "titulo": "NACIONALIDAD",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1671392580,
    "tipo": "texto",
    "titulo": "DOMICILIO",
    "ayuda": "Calle y Altura",
    "obligatoria": true
   },
   {
    "id": 158718735,
    "tipo": "parrafo",
    "titulo": "OTROS DATOS DEL DOMICILIO",
    "ayuda": "Piso, departamento, barrio, sección, circunscripción, KM, etc.",
    "obligatoria": false
   },
   {
    "id": 1821348604,
    "tipo": "texto",
    "titulo": "LOCALIDAD",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 936022093,
    "tipo": "texto",
    "titulo": "PARTIDO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 470082447,
    "tipo": "texto",
    "titulo": "CODIGO POSTAL",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 673727184,
    "tipo": "texto",
    "titulo": "CORREO ELECTRONICO",
    "ayuda": "Uno por persona. Ejemplo: dos atletas menores que sean herman@s y no tengan dirección de correo propia, deben registrar uno el correo del padre y otr@ el correo de la madre.",
    "obligatoria": true,
    "validacion": "email"
   },
   {
    "id": 550705524,
    "tipo": "texto",
    "titulo": "TELEFONO DE CONTACTO",
    "ayuda": "Anteponer el código de área, consignar solo números.",
    "obligatoria": true,
    "validacion": "numero"
   },
   {
    "id": 1789733306,
    "tipo": "lista",
    "titulo": "DEPORTE",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Artístico"
     },
     {
      "rotulo": "Velocidad"
     },
     {
      "rotulo": "Hockey"
     },
     {
      "rotulo": "Otro"
     }
    ]
   },
   {
    "id": 13000283,
    "tipo": "opcion",
    "titulo": "TIENE CERTIFICADO MEDICO?",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Sí",
      "salto": 2837880
     },
     {
      "rotulo": "No",
      "salto": 642911103
     }
    ]
   },
   {
    "id": 2837880,
    "tipo": "seccion",
    "titulo": "Certificado Medico",
    "ayuda": "Formulario disponible para su descarga:\nARTISTICO => [enlace omitido en la prueba]\nVELOCIDAD   => [enlace omitido en la prueba]"
   },
   {
    "id": 1904583670,
    "tipo": "fecha",
    "titulo": "FECHA EMISION CERTIFICADO MEDICO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 434152322,
    "tipo": "texto",
    "titulo": "APELLIDO Y NOMBRE DEL MEDICO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1761280741,
    "tipo": "texto",
    "titulo": "NUMERO DE MATRICULA DEL MEDICO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 77327856,
    "tipo": "archivo",
    "titulo": "CERTIFICADO MEDICO",
    "ayuda": "Si la posee, adjuntar la planilla (Apto médico) vigente",
    "obligatoria": true
   },
   {
    "id": 642911103,
    "tipo": "seccion",
    "titulo": "Certificado WADA",
    "ayuda": "Patinadores mayores de 16 años y WS, Técnicos, Jueces y Delegados deben obtener el certificado WADA. Para realizarlo, acceder al siguiente link [enlace omitido en la prueba]"
   },
   {
    "id": 1115544486,
    "tipo": "opcion",
    "titulo": "TIENE CERTIFICADO WADA?",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Sí",
      "salto": 519574604
     },
     {
      "rotulo": "No",
      "salto": 119955917
     }
    ]
   },
   {
    "id": 519574604,
    "tipo": "seccion",
    "titulo": "Subir certificado WADA",
    "ayuda": ""
   },
   {
    "id": 1544229289,
    "tipo": "fecha",
    "titulo": "FECHA EMISION CERTIFICADO WADA",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 828742133,
    "tipo": "archivo",
    "titulo": "CERTIFICADO WADA",
    "ayuda": "Si lo posee, adjuntarlo",
    "obligatoria": true
   },
   {
    "id": 119955917,
    "tipo": "seccion",
    "titulo": "Menores de Edad",
    "ayuda": "Este apartado lo completan únicamente los padres de menores de edad (hasta los 17 años)"
   },
   {
    "id": 1048297,
    "tipo": "opcion",
    "titulo": "Es menor?",
    "ayuda": "",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Sí",
      "salto": 1951630528
     },
     {
      "rotulo": "No",
      "salto": "enviar"
     }
    ]
   },
   {
    "id": 1951630528,
    "tipo": "seccion",
    "titulo": "Datos Padres",
    "ayuda": ""
   },
   {
    "id": 1673856412,
    "tipo": "texto",
    "titulo": "Apellido y Nombre de la Madre",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 559262066,
    "tipo": "texto",
    "titulo": "Número de DNI de la Madre",
    "ayuda": "Solo  números, sin puntos",
    "obligatoria": true,
    "validacion": "numero"
   },
   {
    "id": 801104838,
    "tipo": "archivo",
    "titulo": "Foto frente DNI de la Madre",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   },
   {
    "id": 676702845,
    "tipo": "archivo",
    "titulo": "Foto dorso DNI de la Madre",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   },
   {
    "id": 1863275220,
    "tipo": "texto",
    "titulo": "Apellido y Nombre del Padre",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1516255379,
    "tipo": "texto",
    "titulo": "Número de DNI del Padre",
    "ayuda": "Solo  números, sin puntos",
    "obligatoria": true,
    "validacion": "numero"
   },
   {
    "id": 1246498842,
    "tipo": "archivo",
    "titulo": "Foto frente DNI del Padre",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   },
   {
    "id": 517420443,
    "tipo": "archivo",
    "titulo": "Foto dorso DNI del Padre",
    "ayuda": "Un solo archivo (imagen o PDF)",
    "obligatoria": true
   }
  ]
 },
 {
  "nombre": "TEST_AG_AptosFisicos2026",
  "descripcion": "FORMULARIO DE PRUEBA. No es un formulario oficial ni está vinculado a ninguna federación. Usar solo datos y archivos ficticios.",
  "items": [
   {
    "id": 859855460,
    "tipo": "texto",
    "titulo": "DNI",
    "ayuda": "El mismo que se registró en  el padrón",
    "obligatoria": true,
    "validacion": "numero"
   },
   {
    "id": 1062010335,
    "tipo": "texto",
    "titulo": "APELLIDOS",
    "ayuda": "Tal y como que se registró en  el padrón",
    "obligatoria": true
   },
   {
    "id": 764603665,
    "tipo": "texto",
    "titulo": "NOMBRES",
    "ayuda": "Tal y como que se registró en el padrón",
    "obligatoria": true
   },
   {
    "id": 2033320254,
    "tipo": "lista",
    "titulo": "Club",
    "ayuda": "Si su club no aparece en el listado seleccione \"Club no listado (PRUEBA)\" y dé aviso a  [correo omitido en la prueba]",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Alianza Colón"
     },
     {
      "rotulo": "Asociación Civil Campana Sobre Ruedas"
     },
     {
      "rotulo": "Club no listado (PRUEBA)"
     },
     {
      "rotulo": "Campana sobre Ruedas"
     },
     {
      "rotulo": "Cebras de Pergamino"
     },
     {
      "rotulo": "Club Atlético 9 de Julio"
     },
     {
      "rotulo": "Club Atlético Argentino Rojas"
     },
     {
      "rotulo": "Club Atlético El Fortín"
     },
     {
      "rotulo": "Club Atlético Jorge Newbery"
     },
     {
      "rotulo": "Club Atlético Porteño de Chacabuco"
     },
     {
      "rotulo": "Club Atlético y Social Dudignac (CASD)"
     },
     {
      "rotulo": "Club Deportivo Argentino"
     },
     {
      "rotulo": "Club Municipal Chacabuco"
     },
     {
      "rotulo": "Club San Martín"
     },
     {
      "rotulo": "Club Social y Deportivo Banfield San Pedro"
     },
     {
      "rotulo": "Club Social y Deportivo Independiente de Mones Cazón"
     },
     {
      "rotulo": "Club Vélez Sarsfield de Martínez"
     },
     {
      "rotulo": "Escuela de Rollers Baradero"
     },
     {
      "rotulo": "Huincaló de San Pedro"
     },
     {
      "rotulo": "Juventud de Belgrano"
     },
     {
      "rotulo": "Loop Escuela de Patín Artístico (Rojas)"
     },
     {
      "rotulo": "Mercedes B"
     },
     {
      "rotulo": "Paraná FC San Pedro"
     },
     {
      "rotulo": "Patín Artístico Bragado"
     },
     {
      "rotulo": "Patín Visión"
     },
     {
      "rotulo": "Viamonte Fútbol Club"
     },
     {
      "rotulo": "Villa Dalmine"
     }
    ]
   },
   {
    "id": 1983536038,
    "tipo": "opcion",
    "titulo": "Atleta empadronado?",
    "ayuda": "Si todavía no se encuentra empadronado (ingresa en 2026 por primera vez), deberá completar el formulario del año en curso  [enlace omitido en la prueba] (cualquier duda, remitirla a [correo omitido en la prueba])",
    "obligatoria": true,
    "opciones": [
     {
      "rotulo": "Sí",
      "salto": "continuar"
     },
     {
      "rotulo": "No",
      "salto": "enviar"
     }
    ]
   },
   {
    "id": 1307003404,
    "tipo": "seccion",
    "titulo": "Registrado en el padrón ",
    "ayuda": "Si ya se encuentre empadronado, por favor completar los siguientes datos:"
   },
   {
    "id": 1075489655,
    "tipo": "archivo",
    "titulo": "CERTIFICADO MEDICO",
    "ayuda": "Si la posee, adjuntar la planilla (Apto médico) vigente:\nARTISTICO => [enlace omitido en la prueba]\nCARRERA   => [enlace omitido en la prueba]",
    "obligatoria": true
   },
   {
    "id": 856842522,
    "tipo": "fecha",
    "titulo": "FECHA EMISION CERTIFICADO MEDICO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1096332810,
    "tipo": "texto",
    "titulo": "APELLIDO Y NOMBRE DEL MEDICO",
    "ayuda": "",
    "obligatoria": true
   },
   {
    "id": 1930729392,
    "tipo": "texto",
    "titulo": "NUMERO DE MATRICULA DEL MEDICO",
    "ayuda": "",
    "obligatoria": true,
    "validacion": "numero"
   }
  ]
 }
];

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
