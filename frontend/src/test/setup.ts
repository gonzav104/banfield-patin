import '@testing-library/jest-dom/vitest';
import { configure } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';

// Asynchronous queries (findBy*, waitFor) wait up to 3 s instead of the 1 s default. Under CPU contention (several suites
// on one machine, a busy CI runner) 1 s was not enough and different tests failed at random; 3 s stays below the 5 s limit
// of a whole test, so a real failure is still reported as the missing element and not as a test timeout.
configure({ asyncUtilTimeout: 3000 });

// Every test starts on the same day, whatever the real date is: the season 2026 is open and nothing expires when the year
// changes. Only `Date` is controlled, and it advances as usual; timers stay real. A test about another day calls vi.setSystemTime itself.
beforeEach(() => {
  vi.useFakeTimers({ now: new Date('2026-12-15T15:00:00Z'), toFake: ['Date'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
});
