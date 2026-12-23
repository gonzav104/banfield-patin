/**
 * Every date and time of a competition is read and typed in the school's zone, whatever the browser's zone is
 * (docs/F6-COMPETENCIAS.md, R11).
 */
export const SCHOOL_ZONE = 'America/Argentina/Buenos_Aires';

const wallClock = new Intl.DateTimeFormat('en-CA', {
  timeZone: SCHOOL_ZONE, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
});

/** The school's wall time of an instant, expressed as if it were UTC. */
function wallTime(instant: number): number {
  const parts = Object.fromEntries(wallClock.formatToParts(instant).map((p) => [p.type, Number(p.value)])) as Record<Intl.DateTimeFormatPartTypes, number>;
  return Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute, parts.second);
}

/** An ISO instant as the value of a `datetime-local` input (`aaaa-mm-ddThh:mm`) in the school's zone. */
export function toSchoolInput(iso: string): string {
  const instant = Date.parse(iso);
  return Number.isNaN(instant) ? '' : new Date(wallTime(instant)).toISOString().slice(0, 16);
}

/** The instant (ISO, UTC) of a `datetime-local` value typed in the school's zone. */
export function fromSchoolInput(value: string): string {
  const guess = Date.parse(`${value}:00Z`);
  const first = guess - (wallTime(guess) - guess);
  // Asked again at the resulting instant, so a change of offset between the two never shifts the result.
  return new Date(guess - (wallTime(first) - first)).toISOString();
}

const instantFormat = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: SCHOOL_ZONE });
/** A calendar day has no zone: it is formatted in UTC so that it never moves. */
const dayFormat = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeZone: 'UTC' });

export function formatInstant(iso: string): string {
  const instant = new Date(iso);
  return Number.isNaN(instant.getTime()) ? iso : instantFormat.format(instant);
}

export function formatDay(day: string): string {
  const instant = new Date(`${day}T00:00:00Z`);
  return Number.isNaN(instant.getTime()) ? day : dayFormat.format(instant);
}

const dayPart = new Intl.DateTimeFormat('es-AR', { day: 'numeric', timeZone: 'UTC' });
const monthPart = new Intl.DateTimeFormat('es-AR', { month: 'short', timeZone: 'UTC' });

/** The same calendar day in pieces, for a date block. */
export function formatDayParts(day: string): { day: string; month: string; year: string } {
  const instant = new Date(`${day}T00:00:00Z`);
  if (Number.isNaN(instant.getTime())) return { day, month: '', year: '' };
  return { day: dayPart.format(instant), month: monthPart.format(instant).replace('.', ''), year: day.slice(0, 4) };
}
