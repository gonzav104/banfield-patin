const money = new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' });
const day = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeZone: 'UTC' });
const instant = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Argentina/Buenos_Aires' });

/** An amount the backend sends as a decimal string («15000.00»). Anything else is shown as informed, never invented. */
export function formatMoney(value: string): string {
  return /^-?\d+(\.\d+)?$/.test(value) ? money.format(Number(value)) : value;
}

/** A calendar date («2026-03-01»), without any time-zone shift. */
export function formatDay(value: string): string {
  const date = new Date(`${value}T00:00:00Z`);
  return Number.isNaN(date.getTime()) ? value : day.format(date);
}

export function formatInstant(value: string | null): string {
  return value === null || Number.isNaN(Date.parse(value)) ? 'Sin dato' : instant.format(new Date(value));
}
