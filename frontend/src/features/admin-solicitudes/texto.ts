import { z } from 'zod';

/** The code points `Character.isWhitespace` accepts: what the backend's `String.strip` removes. All are in the BMP. */
function esBlancoJava(codigo: number) {
  return (codigo >= 0x09 && codigo <= 0x0d) || (codigo >= 0x1c && codigo <= 0x20) || codigo === 0x1680
    || (codigo >= 0x2000 && codigo <= 0x2006) || (codigo >= 0x2008 && codigo <= 0x200a)
    || codigo === 0x2028 || codigo === 0x2029 || codigo === 0x205f || codigo === 0x3000;
}

export function recortarComoBackend(texto: string) {
  let inicio = 0;
  let fin = texto.length;
  while (inicio < fin && esBlancoJava(texto.charCodeAt(inicio))) inicio++;
  while (fin > inicio && esBlancoJava(texto.charCodeAt(fin - 1))) fin--;
  return texto.slice(inicio, fin);
}

/**
 * Observation text of a responsibility request. The backend measures the stripped text in UTF-16 units (Java
 * `String.length`), which is what `length` counts here too; a native `maxLength` would cut the untrimmed value instead.
 */
export const observacionC4 = z.string().transform(recortarComoBackend).superRefine((texto, contexto) => {
  // Stricter than the backend on purpose: text made only of non-breaking spaces would reach the family as nothing.
  if (!texto.trim()) contexto.addIssue({ code: 'custom', message: 'Escribí qué debe corregir la familia.' });
  if (texto.length <= 500) return;
  const soloPorSimbolos = Array.from(texto).length <= 500;
  contexto.addIssue({
    code: 'custom',
    message: 'Usá hasta 500 caracteres.' + (soloPorSimbolos ? ' Los emojis y algunos símbolos cuentan como dos.' : ''),
  });
});
