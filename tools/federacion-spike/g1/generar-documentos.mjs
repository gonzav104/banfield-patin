// Crea los PDF sintéticos de G1 FUERA del repositorio. Uso: node g1/generar-documentos.mjs <directorio-nuevo>
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const DOCUMENTOS = [
  'solicitud-licencia', 'dni-deportista-frente', 'dni-deportista-dorso', 'certificado-medico', 'certificado-wada',
  'dni-madre-frente', 'dni-madre-dorso', 'dni-padre-frente', 'dni-padre-dorso',
];

export function pdf(nombre) {
  const texto = ['DOCUMENTO SINTETICO DE PRUEBA', 'Sin validez. No corresponde a ninguna persona.', nombre]
    .map((linea, i) => `BT /F1 18 Tf 60 ${760 - i * 40} Td (${linea}) Tj ET`).join('\n');
  const objetos = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>',
    `<< /Length ${texto.length} >>\nstream\n${texto}\nendstream`,
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
  ];
  let salida = '%PDF-1.4\n';
  const posiciones = objetos.map((objeto, i) => {
    const posicion = salida.length;
    salida += `${i + 1} 0 obj\n${objeto}\nendobj\n`;
    return posicion;
  });
  const xref = salida.length;
  salida += `xref\n0 ${objetos.length + 1}\n0000000000 65535 f \n`
    + posiciones.map((p) => `${String(p).padStart(10, '0')} 00000 n \n`).join('')
    + `trailer\n<< /Size ${objetos.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF\n`;
  return Buffer.from(salida, 'latin1');
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const destino = resolve(process.argv[2] ?? '');
  const repositorio = resolve(fileURLToPath(import.meta.url), '../../../..');
  if (!process.argv[2] || !relative(repositorio, destino).startsWith('..')) {
    console.error('Indicá un directorio FUERA del repositorio.');
    process.exit(1);
  }
  if (existsSync(destino)) {
    console.error('El directorio ya existe: usá uno nuevo.');
    process.exit(1);
  }
  mkdirSync(destino, { recursive: true });
  for (const nombre of DOCUMENTOS) writeFileSync(join(destino, `PRUEBA-${nombre}.pdf`), pdf(nombre));
  console.log(`${DOCUMENTOS.length} documentos sintéticos en ${destino}`);
}
