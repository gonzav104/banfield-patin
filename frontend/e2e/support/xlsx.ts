import { crc32, inflateRawSync } from 'node:zlib';

/**
 * A small reader of .xlsx files, independent of the library that writes them (Apache POI, in the backend). It exists so the E2E can tell a
 * workbook from bytes that only start like one: every ZIP starts with «PK», also a truncated one or one mangled as text.
 *
 * `readWorkbook` throws unless the whole package is sound: central directory, sizes and CRC of every part, a declared content type
 * for each one, well-formed XML, and relationships whose targets exist. No dependency: `node:zlib` inflates and checks.
 */
export interface Workbook {
  /** Sheet names in order. */
  sheets: string[];
  /** The sheet the file opens on. */
  active: string;
  /** The text of a cell, or its stored number without exponent or trailing zeros; '' when empty. */
  cell: (sheet: string, reference: string) => string;
  formula: (sheet: string, reference: string) => string | null;
  /** Bytes of each picture, by part name. */
  images: Record<string, number>;
}

const END_OF_DIRECTORY = 0x06054b50;
const DIRECTORY_ENTRY = 0x02014b50;
const LOCAL_ENTRY = 0x04034b50;
const MAIN_TYPE = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml';

export function unzip(file: Buffer): Map<string, Buffer> {
  let end = file.length - 22;
  while (end >= 0 && file.readUInt32LE(end) !== END_OF_DIRECTORY) end--;
  if (end < 0) throw new Error('Not a complete ZIP: there is no end of central directory.');
  if (end + 22 + file.readUInt16LE(end + 20) !== file.length) throw new Error('Broken ZIP: bytes after the end of the directory.');
  const parts = new Map<string, Buffer>();
  const total = file.readUInt16LE(end + 10);
  let at = file.readUInt32LE(end + 16);
  for (let i = 0; i < total; i++) {
    if (file.readUInt32LE(at) !== DIRECTORY_ENTRY) throw new Error('Broken ZIP: bad central directory.');
    const [method, crc, packed, size] = [file.readUInt16LE(at + 10), file.readUInt32LE(at + 16), file.readUInt32LE(at + 20), file.readUInt32LE(at + 24)];
    const [nameLength, extraLength, commentLength, local] = [file.readUInt16LE(at + 28), file.readUInt16LE(at + 30), file.readUInt16LE(at + 32), file.readUInt32LE(at + 42)];
    const name = file.subarray(at + 46, at + 46 + nameLength).toString('utf8');
    if (file.readUInt32LE(local) !== LOCAL_ENTRY) throw new Error(`Broken ZIP: ${name} is not where the directory says.`);
    const start = local + 30 + file.readUInt16LE(local + 26) + file.readUInt16LE(local + 28);
    const raw = file.subarray(start, start + packed);
    if (method !== 0 && method !== 8) throw new Error(`Broken ZIP: ${name} uses an unknown compression.`);
    const content = method === 8 ? inflateRawSync(raw) : raw;
    if (content.length !== size || crc32(content) !== crc) throw new Error(`Broken ZIP: ${name} does not match its size or CRC.`);
    if (parts.has(name)) throw new Error(`Broken ZIP: ${name} is repeated.`);
    parts.set(name, content);
    at += 46 + nameLength + extraLength + commentLength;
  }
  return parts;
}

const ENTITIES: Record<string, string> = { lt: '<', gt: '>', quot: '"', apos: "'", amp: '&' };
const decode = (text: string) =>
  text.replace(/&(?:#x([0-9a-f]+)|#(\d+)|(\w+));/gi, (_, hex?: string, dec?: string, name?: string) =>
    name ? (ENTITIES[name] ?? '') : String.fromCodePoint(hex ? parseInt(hex, 16) : Number(dec)));

/** Opening tags called `name` (any prefix), as attribute maps. */
function tags(xml: string, name: string): Record<string, string>[] {
  return [...xml.matchAll(new RegExp(`<(?:\\w+:)?${name}(\\s[^>]*?)?/?>`, 'g'))].map((match) =>
    Object.fromEntries([...(match[1] ?? '').matchAll(/([\w:]+)="([^"]*)"/g)].map((a) => [a[1]!, decode(a[2]!)])));
}

/** The text of every `<t>` inside a piece of XML, joined: rich text is split in runs. */
const plainText = (xml: string) => decode([...xml.matchAll(/<(?:\w+:)?t(?:\s[^>]*)?>([^<]*)<\/(?:\w+:)?t>/g)].map((m) => m[1]).join(''));

/** Every tag closed in order and no loose `&` or `<`: what a strict XML parser, Excel's among them, stops at. */
function checkXml(name: string, xml: string): void {
  const open: string[] = [];
  const markup = /<\?[^]*?\?>|<!--[^]*?-->|<(\/?)([\w:.-]+)((?:\s+[\w:.-]+\s*=\s*(?:"[^"<]*"|'[^'<]*'))*)\s*(\/?)>/g;
  const rest = xml.replace(markup, (_, closing?: string, tag?: string, attributes?: string, alone?: string) => {
    if (closing && open.pop() !== tag) throw new Error(`Broken XML in ${name}: </${tag}> closes nothing.`);
    if (tag && !closing && !alone) open.push(tag);
    return attributes ?? '';
  });
  if (open.length > 0) throw new Error(`Broken XML in ${name}: <${open.pop()}> is never closed.`);
  if (/<|&(?!(?:lt|gt|amp|quot|apos|#\d+|#x[0-9a-f]+);)/i.test(rest)) throw new Error(`Broken XML in ${name}: loose markup.`);
}

function checkPackage(parts: Map<string, Buffer>): (name: string) => string {
  const text = (name: string) => {
    const part = parts.get(name);
    if (!part) throw new Error(`Incomplete workbook: ${name} is missing.`);
    return part.toString('utf8');
  };
  const types = text('[Content_Types].xml');
  const byExtension = new Set(tags(types, 'Default').map((t) => t.Extension!.toLowerCase()));
  const byPart = new Map(tags(types, 'Override').map((t) => [t.PartName!.slice(1), t.ContentType!]));
  if (byPart.get('xl/workbook.xml') !== MAIN_TYPE) throw new Error('Not an .xlsx workbook: wrong content type.');
  for (const name of byPart.keys()) text(name);
  for (const name of parts.keys()) {
    if (/\.(xml|rels)$/.test(name)) checkXml(name, text(name));
    if (name !== '[Content_Types].xml' && !byPart.has(name) && !byExtension.has(name.split('.').pop()!.toLowerCase())) throw new Error(`Broken workbook: ${name} has no content type.`);
    if (!name.endsWith('.rels')) continue;
    for (const relation of tags(text(name), 'Relationship')) if (relation.TargetMode !== 'External') text(target(name, relation.Target!));
  }
  return text;
}

/** Where a relationship written in `xl/_rels/workbook.xml.rels` (for example) points to. */
const target = (relations: string, to: string) => new URL(to, `file:///${relations.replace('_rels/', '').replace(/\.rels$/, '')}`).pathname.slice(1);

export function readWorkbook(file: Buffer): Workbook {
  const parts = unzip(file);
  const text = checkPackage(parts);
  const workbook = text('xl/workbook.xml');
  const relations = new Map(tags(text('xl/_rels/workbook.xml.rels'), 'Relationship').map((r) => [r.Id!, target('xl/_rels/workbook.xml.rels', r.Target!)]));
  const sheets = new Map(tags(workbook, 'sheet').map((s) => [s.name!, relations.get(s['r:id']!)!]));
  const shared = parts.has('xl/sharedStrings.xml') ? [...text('xl/sharedStrings.xml').matchAll(/<si(?:\s[^>]*)?>(.*?)<\/si>|<si\/>/gs)].map((m) => plainText(m[1] ?? '')) : [];

  const find = (sheet: string, reference: string) => {
    const part = sheets.get(sheet);
    if (!part) throw new Error(`There is no sheet «${sheet}».`);
    const match = new RegExp(`<c r="${reference}"([^>]*?)(?:/>|>(.*?)</c>)`, 's').exec(text(part));
    return { attributes: match?.[1] ?? '', body: match?.[2] ?? '' };
  };
  return {
    sheets: [...sheets.keys()],
    active: [...sheets.keys()][Number(tags(workbook, 'workbookView')[0]?.activeTab ?? 0)]!,
    cell: (sheet, reference) => {
      const { attributes, body } = find(sheet, reference);
      const value = /<v>([^<]*)<\/v>/.exec(body)?.[1] ?? '';
      if (/ t="s"/.test(attributes)) return shared[Number(value)] ?? '';
      if (/ t="inlineStr"/.test(attributes)) return plainText(body);
      return / t="(?!n")/.test(attributes) || value === '' ? decode(value) : String(Number(value)); // 4.0E7 and 40000000 are the same number
    },
    formula: (sheet, reference) => {
      const match = /<f(?:\s[^>]*)?>([^<]*)<\/f>/.exec(find(sheet, reference).body);
      return match ? decode(match[1]!) : null;
    },
    images: Object.fromEntries([...parts].filter(([name]) => name.startsWith('xl/media/')).map(([name, content]) => [name, content.length])),
  };
}

/** The date an Excel serial number stands for, as YYYY-MM-DD. */
export const serialToDay = (serial: string) => new Date(Date.UTC(1899, 11, 30) + Number(serial) * 86_400_000).toISOString().slice(0, 10);
