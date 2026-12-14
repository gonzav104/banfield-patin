// Completa el formulario abierto desde el panel, página por página. Los únicos clics son sobre opciones, «Agregar archivo» y
// «Siguiente», y pasan todos por «pulsar», que nunca actúa sobre algo que envíe. No genera teclas ni llama a «submit».
// Si una página no coincide exactamente con lo esperado, no escribe nada.
/* global chrome */
(async () => {
  const limpio = (t) => (t ?? '').replace(/\s+/g, ' ').replace(/\s*\*\s*$/, '').trim();
  const visible = (el) => el.getClientRects().length > 0;
  const pausa = (ms) => new Promise((listo) => setTimeout(listo, ms));
  const AGREGAR = /(agregar|añadir) archivo|add file/i;
  const ADJUNTO = 'a[href*="drive.google.com"], [aria-label*="Quitar archivo"], [aria-label*="Remove file"]';
  const SIGUIENTE = /^(siguiente|next)$/i;
  const ENVIAR = /^(enviar|submit)$/i;
  const INTENTOS_SELECTOR = 45;
  const enviar = (mensaje) => chrome.runtime.sendMessage(mensaje);
  // «Detener»: desde ese momento no se inicia ningún clic, escritura, pedido de documento ni avance.
  let detenido = false;
  const DETENIDO = 'Detenido. No se inician más acciones; un archivo que ya se estaba cargando puede terminar: revisalo.';
  const boton = (texto) => [...document.querySelectorAll('[role="button"], button')]
    .find((b) => visible(b) && texto.test(limpio(b.textContent)));

  // Más amplio que ENVIAR a propósito: ante la duda, no se pulsa ni se deja enviar con Enter.
  const DICE_ENVIAR = /^(enviar|submit)\b/i;
  const diceEnviar = (el) => [el.textContent, el.value, el.getAttribute('aria-label')].some((t) => DICE_ENVIAR.test(limpio(t)));
  const hayEnviar = () => [...document.querySelectorAll('[role="button"], button, input[type="submit"], input[type="image"]')]
    .some((b) => visible(b) && diceEnviar(b));

  /** Único punto de clic: nunca sobre «Enviar» ni sobre un botón que envíe un <form>. */
  function pulsar(el) {
    const control = el?.closest('[role="button"], button, input');
    const envia = control && ((control.form && ['submit', 'image'].includes(control.type)) || diceEnviar(control));
    if (detenido || !el || envia) return false;
    el.click();
    return true;
  }

  const estado = await enviar({ tipo: 'estado' });
  if (!estado) return;
  const { entrega } = estado;

  // «Enviar» lo pulsa la persona (con el ratón o el teclado); solo se avisa para que el resultado quede por confirmar.
  const alEnviar = (e) => {
    if (e.type === 'keydown' && e.key !== 'Enter' && e.key !== ' ') return;
    const pulsado = e.target.closest?.('[role="button"], button');
    if (e.isTrusted && pulsado && ENVIAR.test(limpio(pulsado.textContent))) chrome.runtime.sendMessage({ tipo: 'envio-iniciado' });
  };
  document.addEventListener('click', alEnviar, true);
  document.addEventListener('keydown', alEnviar, true);
  // Enter en un campo (o Ctrl/⌘+Enter) puede enviar sin pasar por el botón: con «Enviar» a la vista se anula.
  addEventListener('keydown', (e) => {
    if (e.key !== 'Enter' || !(e.ctrlKey || e.metaKey || e.target.matches?.('input')) || !hayEnviar()) return;
    e.preventDefault();
    e.stopImmediatePropagation();
  }, true);
  // Sin datos (vencidos, reemplazados o ya enviados) solo queda el aviso de «Enviar».
  if (!entrega) return;

  const botonAgregar = (el) => [...el.querySelectorAll('[role="button"], button')]
    .find((b) => AGREGAR.test(`${b.getAttribute('aria-label') ?? ''} ${b.textContent}`));

  function tipoDe(el) {
    if (botonAgregar(el) || el.querySelector(ADJUNTO)) return 'archivo';
    if (el.querySelector('[role="radio"]')) return 'opcion';
    if (el.querySelector('[role="listbox"]')) return 'lista';
    if (el.querySelector('input[type="date"]')) return 'fecha';
    if (el.querySelector('textarea')) return 'parrafo';
    if (el.querySelector('input[type="text"], input[type="email"], input[type="number"]')) return 'texto';
    return null;
  }

  const preguntas = () => [...document.querySelectorAll('[role="listitem"]')]
    .filter((el) => !el.parentElement.closest('[role="listitem"]') && visible(el))
    .map((el) => ({ el, titulo: limpio(el.querySelector('[role="heading"]')?.textContent), tipo: tipoDe(el) }))
    .filter((p) => p.titulo && p.tipo);

  function escribir(el, valor) {
    if (detenido) return false;
    const prototipo = el instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    el.focus();
    Object.getOwnPropertyDescriptor(prototipo, 'value').set.call(el, valor);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    el.blur();
    return el.value === valor;
  }

  /** Espera a que se cumpla la condición (no un tiempo fijo) y devuelve lo que dio, o nulo si vence el plazo. */
  async function hasta(condicion, plazo = 3000) {
    for (const fin = Date.now() + plazo; Date.now() < fin && !detenido; await pausa(100)) {
      const resultado = condicion();
      if (resultado) return resultado;
    }
    return detenido ? null : condicion() || null;
  }

  const valorElegido = (el) => el.querySelector('[role="option"][aria-selected="true"]')?.getAttribute('data-value') ?? '';

  // En Google, una lista cerrada ya tiene todas sus opciones con caja, y el clic sobre el «listbox» no hace nada: se abre
  // con un clic sobre su opción marcada y se elige en el menú abierto, que es otro contenedor.
  async function elegirDeLista(el, valor) {
    const lista = el.querySelector('[role="listbox"]');
    const abierta = () => lista.getAttribute('aria-expanded') === 'true';
    const listo = () => !abierta() && valorElegido(el) === valor;
    if (listo()) return true;
    const marcada = lista.querySelector('[role="option"][aria-selected="true"]') ?? lista.querySelector('[role="option"]');
    const cerrado = marcada?.parentElement;
    if (!abierta()) {
      pulsar(marcada);
      await hasta(() => abierta() || listo());
    }
    // Opciones de esta pregunta (o fuera de toda pregunta), prefiriendo las del menú abierto.
    const opcion = (cumple) => {
      const candidatas = [...document.querySelectorAll('[role="option"]')].filter((o) => visible(o)
        && cumple(o) && (el.contains(o) || !o.closest('[role="listitem"]')));
      return candidatas.find((o) => o.parentElement !== cerrado) ?? candidatas[0];
    };
    // Mientras el menú se despliega Google puede ignorar el clic: se reintenta solo si sigue abierto y sin elegir.
    for (let intento = 0; intento < 3 && abierta() && !detenido; intento += 1) {
      const buscada = await hasta(() => opcion((o) => o.getAttribute('data-value') === valor));
      if (!buscada) break;
      pulsar(buscada);
      await hasta(listo, 1000);
    }
    if (await hasta(listo, 500)) return true;
    // Ante un fallo no se deja el menú abierto: pulsar lo que ya estaba marcado lo cierra sin cambiar el valor.
    for (let intento = 0; intento < 3 && abierta() && !detenido; intento += 1) {
      pulsar(opcion((o) => o.getAttribute('aria-selected') === 'true'));
      await hasta(() => !abierta(), 1000);
    }
    return false;
  }

  async function aplicar({ el, tipo }, valor) {
    if (tipo === 'opcion') {
      const radio = [...el.querySelectorAll('[role="radio"]')]
        .find((o) => (o.getAttribute('data-value') ?? limpio(o.getAttribute('aria-label') ?? o.textContent)) === valor);
      pulsar(radio);
      await pausa(300);
      return radio?.getAttribute('aria-checked') === 'true';
    }
    if (tipo === 'lista') return elegirDeLista(el, valor);
    return escribir(el.querySelector('textarea, input:not([type="hidden"])'), valor);
  }

  // Un aviso propio, aislado de los estilos y de las preguntas de la página.
  const caja = document.createElement('div');
  caja.id = 'banfield-federacion';
  const raiz = caja.attachShadow({ mode: 'open' });
  raiz.innerHTML = `<style>
    div{position:fixed;right:16px;bottom:16px;width:320px;max-height:60vh;overflow:auto;z-index:2147483647;background:#fff;
      color:#111;border:2px solid #14532d;border-radius:8px;padding:12px;font:14px/1.4 system-ui,sans-serif;box-shadow:0 4px 16px #0004}
    button{margin:8px 8px 0 0;padding:6px 12px;border-radius:6px;border:1px solid #14532d;background:#14532d;color:#fff;cursor:pointer}
    button+button{background:#fff;color:#14532d} p{margin:6px 0 0}
  </style><div role="region" aria-label="Banfield"><strong></strong><p role="status"></p>
    <button type="button" data-accion="completar">Completar formulario</button><button type="button" data-accion="detener">Detener</button></div>`;
  raiz.querySelector('strong').textContent = `${entrega.formulario.copiaDePrueba ? 'COPIA DE PRUEBA · ' : ''}Banfield — ${entrega.deportista}`;
  // Detenido, ningún avance en curso pisa ese aviso.
  const decir = (texto) => { raiz.querySelector('[role="status"]').textContent = detenido ? DETENIDO : texto; };
  decir('Al completar, los datos y documentos se cargan en este formulario de Google. Vos pulsás «Enviar».');
  document.body.append(caja);

  // Preguntas sin dato que ya se le pidieron a la persona: desde ahí, lo que ella ponga se respeta.
  const pedidas = new Set();
  let trabajando = false;
  const parar = async (texto) => { decir(texto); await enviar({ tipo: 'marcha', corriendo: false }); };
  // El documento se reconoce por su nombre, que Google muestra junto al archivo adjunto.
  const nombreDe = (documentoId) => `banfield-${documentoId.slice(0, 8)}`;
  // Exactamente un archivo, y el de este envío: otro junto al propio también es ajeno.
  const contiene = (el, documentoId) => Boolean(documentoId) && el.querySelector(ADJUNTO) !== null
    && el.querySelectorAll('a[href*="drive.google.com"]').length <= 1
    && el.querySelectorAll('[aria-label*="Quitar archivo"], [aria-label*="Remove file"]').length <= 1
    && el.textContent.includes(nombreDe(documentoId));
  const vigente = async () => Boolean((await enviar({ tipo: 'estado' }))?.entrega);

  async function adjuntar(p, pregunta) {
    // Con otro selector abierto no se sabe a qué pregunta iría el archivo.
    if ((await enviar({ tipo: 'selector-abierto' }))?.abierto) return 'Cerrá el selector de archivos que está abierto';
    pulsar(botonAgregar(p.el));
    for (let intento = 0; intento < INTENTOS_SELECTOR && !detenido; intento += 1) {
      const r = await enviar({ tipo: 'adjuntar', documentoId: pregunta.documentoId, intento });
      if (r?.ok) {
        for (let espera = 0; espera < 120 && !detenido; espera += 1) {
          if (contiene(p.el, pregunta.documentoId)) return true;
          await pausa(500);
        }
        return 'El archivo no quedó adjunto en esta pregunta: revisá en cuál se cargó';
      }
      if (!r?.sinSelector) return r?.mensaje ?? 'No se pudo adjuntar';
      if (intento === 5) decir(`Pulsá «Agregar archivo» en «${p.titulo}»: el documento se adjunta solo.`);
      await pausa(1000);
    }
    return 'No se abrió el selector de archivos';
  }

  async function paginaEsperada() {
    for (let intento = 0; intento < 20; intento += 1) {
      const visibles = preguntas();
      const firma = JSON.stringify(visibles.map((p) => [p.titulo, p.tipo]));
      const pagina = entrega.paginas.find((s) => JSON.stringify(s.preguntas.map((q) => [limpio(q.titulo), q.tipo])) === firma);
      if (pagina) return { visibles, pagina };
      await pausa(300);
    }
    return null;
  }

  async function completarPagina() {
    if (!document.title.includes(entrega.formulario.titulo)) {
      return parar('Este no es el formulario esperado: no se escribió nada.');
    }
    if (!(await vigente())) return parar('Los datos de este envío ya no están disponibles: volvé a abrirlo desde el panel.');
    const hallada = await paginaEsperada();
    if (!hallada) {
      return parar('El formulario cambió o esta página no corresponde: no se escribió nada. Usá la preparación asistida del sistema.');
    }
    const pendientes = [];
    for (const [n, pregunta] of hallada.pagina.preguntas.entries()) {
      if (detenido) return parar(DETENIDO);
      const p = hallada.visibles[n];
      decir(`Completando «${p.titulo}»…`);
      if (p.tipo === 'archivo') {
        if (contiene(p.el, pregunta.documentoId)) continue;
        // Un archivo que no puso este envío (un borrador, uno elegido a mano) puede ser de otra persona.
        if (p.el.querySelector(ADJUNTO)) {
          return parar(`«${p.titulo}» tiene un archivo que no es el de este envío: quitalo y volvé a pulsar «Completar formulario».`);
        }
        if (!pregunta.documentoId) {
          if (pregunta.obligatoria) pendientes.push(p.titulo);
          continue;
        }
        const resultado = await adjuntar(p, pregunta);
        if (detenido) return parar(DETENIDO);
        if (resultado !== true) return parar(`«${p.titulo}»: ${resultado}. Podés reintentar o usar la preparación asistida.`);
      } else if (pregunta.valor === null || pregunta.valor === undefined) {
        // Sin dato en el sistema, al principio no se conserva lo que hubiera: podría venir de un borrador de otra persona.
        const primera = !pedidas.has(p.titulo);
        pedidas.add(p.titulo);
        if (primera && tieneValor(p)) {
          if (p.tipo === 'opcion' || p.tipo === 'lista') {
            pendientes.push(`${p.titulo} (revisá lo marcado)`);
            continue;
          }
          await aplicar(p, '');
        }
        if (pregunta.obligatoria && !tieneValor(p)) pendientes.push(p.titulo);
      } else if (!(await aplicar(p, pregunta.valor))) {
        pendientes.push(p.titulo);
      }
    }
    if (pendientes.length) return parar(`Completá a mano y volvé a pulsar «Completar formulario»: ${pendientes.join(', ')}.`);
    if (detenido) return parar(DETENIDO);
    // En la página de «Enviar» no se pulsa nada más, aunque haya otro botón.
    if (boton(ENVIAR)) return parar('Formulario completo. Revisalo y pulsá «Enviar» vos.');
    const siguiente = boton(SIGUIENTE);
    if (!siguiente) return parar('No se encontró cómo seguir: continuá a mano.');
    const indice = entrega.paginas.indexOf(hallada.pagina);
    // Si ya se intentó avanzar dos veces desde esta página, Google la está devolviendo: no se insiste.
    if (((await enviar({ tipo: 'estado' }))?.avances?.[indice] ?? 0) >= 2) {
      return parar('Google no avanza desde esta página: revisá lo marcado y seguí a mano.');
    }
    await enviar({ tipo: 'avance', pagina: indice });
    const antes = location.href + JSON.stringify(preguntas().map((p) => p.titulo));
    if (!pulsar(siguiente)) return parar('No se encontró cómo seguir: continuá a mano.');
    // Google puede recargar la página o redibujarla: si se recarga, este guion vuelve a empezar y sigue solo.
    for (let espera = 0; espera < 20; espera += 1) {
      await pausa(500);
      if (antes !== location.href + JSON.stringify(preguntas().map((p) => p.titulo))) return completarPagina();
    }
    return parar('Google no avanzó de página: revisá lo marcado y volvé a pulsar «Completar formulario».');
  }

  // Un desplegable sin elegir marca como seleccionada su opción inicial, que no tiene valor.
  const tieneValor = (p) => Boolean(p.el.querySelector('input:not([type="hidden"]), textarea')?.value
    || p.el.querySelector('[role="radio"][aria-checked="true"]')
    || p.el.querySelector('[role="option"][aria-selected="true"]')?.getAttribute('data-value'));

  let reanudar = false;
  async function arrancar(pedido = false) {
    // Lo pedido mientras la corrida detenida termina se atiende al final, nunca en paralelo.
    if (trabajando) {
      reanudar = pedido && detenido;
      return;
    }
    trabajando = true;
    detenido = false;
    try {
      // Al pedirlo la persona se vuelve a contar; al retomar tras una recarga, no.
      await enviar({ tipo: 'marcha', corriendo: true, reiniciar: pedido });
      await completarPagina();
    } catch {
      decir('No se pudo completar. Recargá la página o usá la preparación asistida.');
    } finally {
      trabajando = false;
      if (reanudar) {
        reanudar = false;
        arrancar(true);
      }
    }
  }

  raiz.querySelector('[data-accion="completar"]').addEventListener('click', (e) => { if (e.isTrusted) arrancar(true); });
  raiz.querySelector('[data-accion="detener"]').addEventListener('click', () => { detenido = true; reanudar = false; parar(DETENIDO); });
  if (estado.corriendo) await arrancar();
})();
