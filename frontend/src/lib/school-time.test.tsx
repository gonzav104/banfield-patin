import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterAll, describe, expect, it, vi } from 'vitest';
import { formatInstant as competitionInstant } from '@/features/admin-competencias/datetime';
import { formatInstant as licenseInstant } from '@/features/admin-licencias/format';
import { formatDateTime as invitationInstant } from '@/features/invitations/format';
import { FilaSolicitud } from '@/features/solicitudes-familia/PresentacionSolicitud';
import { schoolDateTime, schoolTime, schoolTimeWithSeconds } from './school-time';

// A browser far from Argentina, set before any formatter is created.
const original = vi.hoisted(() => { const zone = process.env.TZ; process.env.TZ = 'Asia/Tokyo'; return zone; });
afterAll(() => { if (original === undefined) delete process.env.TZ; else process.env.TZ = original; });

const EVENING = '2026-03-10T23:05:09Z';
const MORNING = '2026-03-10T11:05:09Z';
const MIDNIGHT = '2026-03-10T03:00:00Z';
const LATE = '2026-03-11T02:30:00Z'; // still the 10th in Argentina

describe('school date and time', () => {
  it.each([
    ['shared', (iso: string) => schoolDateTime(new Date(iso))],
    ['competitions', competitionInstant],
    ['licenses', licenseInstant],
    ['invitations and accounts', invitationInstant],
  ])('uses 24 hours and the Argentine zone: %s', (_, format) => {
    expect(format(EVENING)).toBe('10 mar 2026, 20:05');
    expect(format(MORNING)).toBe('10 mar 2026, 08:05');
    expect(format(MIDNIGHT)).toBe('10 mar 2026, 00:00');
    expect(format(LATE)).toBe('10 mar 2026, 23:30');
  });

  it('formats the time alone', () => {
    expect(schoolTime(new Date(EVENING))).toBe('20:05');
    expect(schoolTimeWithSeconds(new Date(EVENING))).toBe('20:05:09');
    expect(schoolTimeWithSeconds(new Date(MIDNIGHT))).toBe('00:00:00');
  });

  it('dates a family request in the Argentine zone', () => {
    render(<MemoryRouter><ul><FilaSolicitud to="/x" estado="PENDIENTE" creadaEn={LATE} /></ul></MemoryRouter>);
    expect(screen.getByText('10 mar 2026')).toBeInTheDocument();
  });

  it('is the only place that formats a time of day', () => {
    const sources = import.meta.glob<string>('/src/**/*.{ts,tsx}', { query: '?raw', import: 'default', eager: true });
    const offenders = Object.entries(sources)
      .filter(([path]) => !/\.test\.tsx?$|\/src\/test\/|\/lib\/school-time\.ts$|admin-competencias\/datetime\.ts$/.test(path))
      .filter(([, code]) => /timeStyle|toLocaleTimeString|toLocaleString\(|\bhour: '/.test(code)).map(([path]) => path);
    expect(offenders).toEqual([]);
  });
});
