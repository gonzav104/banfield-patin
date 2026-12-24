/** Every time of day shown in the app: the school's zone and 24 hours, whatever the browser's settings are. */
export const SCHOOL_ZONE = 'America/Argentina/Buenos_Aires';

// Date and time are formatted apart: asking for `h23` in one formatter with both also changes how the date is written.
const day = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeZone: SCHOOL_ZONE });
const time = new Intl.DateTimeFormat('es-AR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZone: SCHOOL_ZONE });
const timeWithSeconds = new Intl.DateTimeFormat('es-AR', { hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23', timeZone: SCHOOL_ZONE });

/** «10 mar 2026» */
export const schoolDay = (instant: Date): string => day.format(instant);
/** «20:05» */
export const schoolTime = (instant: Date): string => time.format(instant);
/** «20:05:09» */
export const schoolTimeWithSeconds = (instant: Date): string => timeWithSeconds.format(instant);
/** «10 mar 2026, 20:05» */
export const schoolDateTime = (instant: Date): string => `${schoolDay(instant)}, ${schoolTime(instant)}`;
