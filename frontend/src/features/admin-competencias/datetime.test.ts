import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { formatDay, formatInstant, fromSchoolInput, toSchoolInput } from './datetime';

// A browser far from Argentina: nothing may depend on its zone.
const original = process.env.TZ;
beforeAll(() => { process.env.TZ = 'Asia/Tokyo'; });
afterAll(() => { process.env.TZ = original; });

describe('school zone conversions', () => {
  it('reads a typed deadline as Argentine time, across midnight', () => {
    expect(fromSchoolInput('2027-05-09T23:59')).toBe('2027-05-10T02:59:00.000Z');
    expect(fromSchoolInput('2027-05-10T00:00')).toBe('2027-05-10T03:00:00.000Z');
    expect(fromSchoolInput('2027-12-31T22:30')).toBe('2028-01-01T01:30:00.000Z');
  });

  it('shows a stored instant as Argentine wall time', () => {
    expect(toSchoolInput('2027-05-10T02:59:00Z')).toBe('2027-05-09T23:59');
    expect(toSchoolInput('2027-05-10T03:00:00.000000Z')).toBe('2027-05-10T00:00');
    expect(formatInstant('2027-05-10T02:59:00Z')).toMatch(/9 may 2027.*11:59|9 may 2027.*23:59/);
  });

  it('never moves a calendar day', () => {
    expect(formatDay('2027-05-10')).toMatch(/10 may 2027/);
  });
});
