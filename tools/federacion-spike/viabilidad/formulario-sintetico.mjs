// Formulario SINTÉTICO local generado desde la estructura pública de 2026 (fixtures/). No es Google Forms: imita secciones, saltos,
// obligatoriedad, un selector de archivos en un iframe de OTRO origen y un envío que puede perder la respuesta. Solo 127.0.0.1.
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { normalizar } from '../src/esquema/normalizar.mjs';

const leer = (ruta) => JSON.parse(readFileSync(new URL(ruta, import.meta.url), 'utf8'));
export const esquemaDe = (formulario) => {
  if (!['padron', 'apto'].includes(formulario)) throw new Error('Formulario desconocido');
  return leer(`../fixtures/${formulario}-2026.esquema.json`);
};

const escuchar = (servidor) => new Promise((listo) => servidor.listen(0, '127.0.0.1', () => listo(`http://127.0.0.1:${servidor.address().port}`)));
const html = (res, cuerpo) => { res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }); res.end(cuerpo); };

const SELECTOR = `<!doctype html><meta charset="utf-8"><input type="file" aria-label="Agregar archivo">
<script>document.querySelector('input').addEventListener('change', async (e) => {
  const f = e.target.files[0]; const entry = new URLSearchParams(location.search).get('entry');
  parent.postMessage({ entry, nombre: f.name, bytes: f.size }, '*');
});</script>`;

function pagina(crudo, origenSelector) {
  const datos = JSON.stringify(crudo).replace(/</g, '\\u003c');
  const contrato = JSON.stringify(normalizar(crudo)).replace(/</g, '\\u003c');
  return `<!doctype html><meta charset="utf-8"><title>Formulario sintético</title><main></main>
<script>window.FB_PUBLIC_LOAD_DATA_=${datos};
const contrato=${contrato}, selector=${JSON.stringify(origenSelector)}, valores={}, archivos={}; let indice=0;
const main=document.querySelector('main');
addEventListener('message',(e)=>{ if(e.origin===selector){ archivos[e.data.entry]=e.data; const s=document.querySelector('[data-entry="'+e.data.entry+'"] output'); if(s) s.textContent='Archivo adjunto: '+e.data.nombre; } });
function pintar(){
  const s=contrato.secciones[indice]; main.innerHTML='<h2>'+s.titulo+'</h2>';
  for(const id of s.preguntas){ const q=contrato.preguntas[id], d=document.createElement('fieldset'); d.dataset.entry=q.entry; d.dataset.tipo=q.tipo;
    d.innerHTML='<legend>'+q.titulo+(q.obligatoria?' *':'')+'</legend>';
    if(q.tipo==='archivo') d.innerHTML+='<iframe title="Selector '+q.entry+'" src="'+selector+'/selector?entry='+q.entry+'"></iframe><output></output>';
    else if(q.tipo==='opcion') d.innerHTML+=q.opciones.map((o)=>'<label><input type="radio" name="entry.'+q.entry+'" value="'+o.rotulo+'">'+o.rotulo+'</label>').join('');
    else if(q.tipo==='lista') d.innerHTML+='<select name="entry.'+q.entry+'"><option></option>'+q.opciones.map((o)=>'<option>'+o.rotulo+'</option>').join('')+'</select>';
    else d.innerHTML+='<input name="entry.'+q.entry+'" aria-label="'+q.titulo+'" type="'+(q.tipo==='fecha'?'date':'text')+'">';
    main.append(d); }
  const b=document.createElement('button'); b.type='button'; b.textContent=siguiente()===null?'Enviar':'Siguiente'; b.onclick=avanzar; main.append(b);
}
function leerSeccion(){ const faltan=[]; for(const id of contrato.secciones[indice].preguntas){ const q=contrato.preguntas[id], n='entry.'+q.entry;
  const v=q.tipo==='archivo'?archivos[q.entry]?.nombre:q.tipo==='opcion'?main.querySelector('[name="'+n+'"]:checked')?.value:main.querySelector('[name="'+n+'"]').value;
  if(v) valores[n]=v; else if(q.obligatoria) faltan.push(q.titulo); } return faltan; }
function siguiente(){ for(const id of contrato.secciones[indice].preguntas){ const q=contrato.preguntas[id];
  const elegido=q.opciones.find((o)=>o.salto && (o.rotulo===valores['entry.'+q.entry] || o.rotulo===main.querySelector('[name="entry.'+q.entry+'"]:checked')?.value));
  if(elegido){ if(elegido.salto==='enviar') return null; if(elegido.salto.startsWith('seccion:')) return contrato.secciones.findIndex((s)=>String(s.id)===elegido.salto.slice(8)); } }
  return indice+1<contrato.secciones.length?indice+1:null; }
main.addEventListener('change',()=>{ const b=main.querySelector('button'); if(b) b.textContent=siguiente()===null?'Enviar':'Siguiente'; });
async function avanzar(){ const faltan=leerSeccion(); if(faltan.length){ alert('Faltan: '+faltan.join(', ')); return; }
  const d=siguiente(); if(d!==null){ indice=d; pintar(); return; }
  try{ const r=await fetch('/formResponse'+location.search,{method:'POST',body:JSON.stringify({valores})}); if(!r.ok) throw 0; main.innerHTML='<p role="status">Se registró tu respuesta</p>'; }
  catch{ main.innerHTML='<p role="alert">No se pudo confirmar el envío</p>'; } }
pintar();</script>`;
}

/** Levanta los dos orígenes. `recibidas` guarda lo que el "proveedor" efectivamente registró. */
export async function levantar() {
  const recibidas = [];
  const selector = createServer((req, res) => html(res, SELECTOR));
  const origenSelector = await escuchar(selector);
  const formulario = createServer((req, res) => {
    const url = new URL(req.url, 'http://127.0.0.1');
    if (req.method === 'POST') {
      let cuerpo = '';
      req.on('data', (t) => { cuerpo += t; });
      req.on('end', () => {
        try { recibidas.push(JSON.parse(cuerpo)); } catch { res.writeHead(400); return res.end(); }
        if (url.searchParams.get('fallo') === 'respuesta-perdida') return req.socket.destroy(); // registrado, pero sin respuesta
        res.writeHead(200); res.end();
      });
      return undefined;
    }
    if (url.searchParams.get('sesion') === 'vencida') return html(res, '<title>Acceso</title><h1>Iniciar sesión</h1><input type="email" aria-label="Correo">');
    const crudo = esquemaDe(url.searchParams.get('formulario') ?? 'padron');
    if (url.searchParams.get('variante') === 'cambiada') crudo.items.push([1, 'PREGUNTA NUEVA', '', 0, [[999, null, 1]]]);
    if (url.searchParams.get('conexion') === 'nueva') res.setHeader('connection', 'close');
    return html(res, pagina(crudo, origenSelector));
  });
  const origen = await escuchar(formulario);
  return { origen, origenSelector, recibidas, cerrar: () => { selector.closeAllConnections(); formulario.closeAllConnections(); selector.close(); formulario.close(); } };
}
