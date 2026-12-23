import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { crc32 } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { readWorkbook, serialToDay, unzip } from './xlsx';

/**
 * The E2E proof of the good-faith list is only worth what this reader detects: it opens the two official templates and refuses what
 * Excel refuses. No browser.
 */
const template = (name: string) => readFileSync(join(process.cwd(), `../backend/src/main/resources/lbf/2026/${name}.xlsx`));

/** The same package with one part rewritten, stored uncompressed with its right size and CRC: only the content is wrong. */
function withPart(file: Buffer, part: string, change: (xml: string) => string): Buffer {
  const locals: Buffer[] = [];
  const directory: Buffer[] = [];
  let offset = 0;
  const parts = unzip(file);
  for (const [name, original] of parts) {
    const content = name === part ? Buffer.from(change(original.toString('utf8'))) : original;
    if (name === part) expect(content.equals(original), 'the change applies').toBe(false);
    const header = Buffer.alloc(30);
    header.writeUInt32LE(0x04034b50, 0);
    header.writeUInt32LE(crc32(content), 14);
    header.writeUInt32LE(content.length, 18);
    header.writeUInt32LE(content.length, 22);
    header.writeUInt16LE(name.length, 26);
    const entry = Buffer.alloc(46);
    entry.writeUInt32LE(0x02014b50, 0);
    header.copy(entry, 16, 14, 28);
    entry.writeUInt32LE(offset, 42);
    locals.push(header, Buffer.from(name), content);
    directory.push(entry, Buffer.from(name));
    offset += 30 + name.length + content.length;
  }
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(parts.size, 10);
  end.writeUInt32LE(Buffer.concat(directory).length, 12);
  end.writeUInt32LE(offset, 16);
  return Buffer.concat([...locals, ...directory, end]);
}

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

  it('opens a package rewritten without damage, so the refusals below are about the damage', () => {
    expect(readWorkbook(withPart(template('apm'), 'xl/sharedStrings.xml', (xml) => xml.replace('ORGANIZADOR', 'A &amp; B'))).sheets).toHaveLength(2);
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
      'extra bytes at the end': Buffer.concat([good, Buffer.from('...')]),
      'a tag closed with another name': withPart(good, 'xl/workbook.xml', (xml) => xml.replace('</workbook>', '</workbookX>')),
      'a loose ampersand': withPart(good, 'xl/sharedStrings.xml', (xml) => xml.replace('ORGANIZADOR', 'A & B')),
    };
    for (const [name, file] of Object.entries(broken)) expect(() => readWorkbook(file), name).toThrow();
  });

  it('reads Excel dates', () => {
    expect(serialToDay('41760')).toBe('2014-05-01');
  });
});
