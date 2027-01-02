import type { Page } from '@playwright/test';

/**
 * A simulated outage of one read leaves the rest of the server answering, so the application recovers by itself and the retry
 * button can vanish under the click. Holding its health check too makes the outage whole. Returns how to let it through again.
 */
export async function holdHealthCheck(page: Page): Promise<() => Promise<void>> {
  const pattern = '**/api/auth/csrf';
  await page.route(pattern, (route) => route.abort('connectionrefused'));
  return () => page.unroute(pattern);
}
