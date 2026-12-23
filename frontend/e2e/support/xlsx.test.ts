import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { readWorkbook, serialToDay } from './xlsx';

/**
 * The E2E proof of the good-faith list is only worth what this reader detects: it opens the two official templates and refuses what
 * Excel refuses. No browser.
 */
const template = (name: string) => readFileSync(join(process.cwd(), `../backend/src/main/resources/lbf/2026/${name}.xlsx`));

describe('reader of the downloaded workbook', () => {
  it('opens the official templates: sheets, texts, formulas and pictures', () => {
    const apm = readWorkbook(template('apm'));
    expect(apm.sheets).toEqual(['LBF APM 2026', 'Hoja1']);
    expect(apm.cell('LBF APM 2026', 'C6') || apm.cell('LBF APM 2026', 'B6')).toContain('FECHA DE EMISION');
    expect(Object.keys(apm.images)).toEqual(['xl/media/image1.jpg']);
    const national = readWorkbook(template('nacional'));
    expect(national.sheets).toEqual(['LBF_Modelo_Federados_', 'LBF_Modelo_Intermedia', 'INSTRUCTIVO']);
    expect(national.formula('LBF_Modelo_Intermedia', 'B13')).toBe('+G13');
    expect(national.formula('LBF_Modelo_Intermedia', 'A13')).toBeNull();
    expect(national.cell('LBF_Modelo_Intermedia', 'E13')).toBe('');
    expect(Object.keys(national.images)).toHaveLength(2);
  });

  it('refuses what only looks like a workbook, even when it starts with PK', () => {
    const good = template('apm');
    const altered = Buffer.from(good);
    altered[Math.floor(good.length / 2)]! ^= 0xff;
    const broken: Record<string, Buffer> = {
      'plain text named .xlsx': Buffer.from('Archivo de demostración: el Excel real lo genera el servidor.'),
      'only the signature': Buffer.from('PK\u0003\u0004 and nothing else'),
      truncated: good.subarray(0, good.length - 500),
      'read as text and written back': Buffer.from(good.toString('utf8'), 'utf8'),
      'one byte changed': altered,
    };
    for (const [name, file] of Object.entries(broken)) expect(() => readWorkbook(file), name).toThrow();
  });

  it('reads Excel dates', () => {
    expect(serialToDay('41760')).toBe('2014-05-01');
  });
});
