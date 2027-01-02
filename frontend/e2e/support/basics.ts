import { expect, type Page } from '@playwright/test';

/** Nothing may overflow horizontally at the current viewport. */
export async function expectNoHorizontalScroll(page: Page): Promise<void> {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
}

/** One level-1 heading and a name on every button, link and field: what a screen reader needs to move around. */
export async function expectAccessibleBasics(page: Page): Promise<void> {
  await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
  const unnamed = await page.evaluate(() => {
    const bad: string[] = [];
    for (const el of document.querySelectorAll<HTMLElement>('button, a[href], input:not([type=hidden]), select, textarea')) {
      if (el.closest('[hidden], dialog:not([open])')) continue;
      const labelled = el.getAttribute('aria-label') ?? el.getAttribute('aria-labelledby');
      const labels = (el as HTMLInputElement).labels ? Array.from((el as HTMLInputElement).labels ?? []).map((l) => l.textContent?.trim()).join('') : '';
      if (!(el.textContent?.trim() || labelled || labels)) bad.push(el.outerHTML.slice(0, 80));
    }
    return bad;
  });
  expect(unnamed, 'every control has an accessible name').toEqual([]);
}

/**
 * No two links or buttons share a point, so a finger on one never reaches another (M10). Compared line by line at phone widths, at
 * 640 px (a 1280 px window at 200 % zoom) and at desktop width. The viewport is left as it was.
 */
export async function expectSeparateTargets(page: Page, screen: string): Promise<void> {
  const before = page.viewportSize();
  for (const width of [360, 390, 640, 1280]) {
    await page.setViewportSize({ width, height: 800 });
    const crossed = await page.evaluate(() => {
      const floating = (el: Element | null): boolean => !!el && (['fixed', 'sticky'].includes(getComputedStyle(el).position) || floating(el.parentElement));
      const targets = [...document.querySelectorAll('a[href], button, summary')].filter((el) => !floating(el) && getComputedStyle(el).visibility !== 'hidden');
      const lines = targets.map((el) => [...el.getClientRects()].filter((r) => r.width > 2 && r.height > 2));
      const found: string[] = [];
      targets.forEach((a, i) => targets.forEach((b, j) => {
        if (j <= i || a.contains(b) || b.contains(a)) return;
        const over = lines[i]!.some((p) => lines[j]!.some((q) => Math.min(p.right, q.right) - Math.max(p.left, q.left) > 1 && Math.min(p.bottom, q.bottom) - Math.max(p.top, q.top) > 1));
        if (over) found.push(`${a.textContent?.trim()} | ${b.textContent?.trim()}`);
      }));
      return found;
    });
    expect(crossed, `${screen} at ${width} px: no touch area crosses another`).toEqual([]);
  }
  if (before) await page.setViewportSize(before);
}
