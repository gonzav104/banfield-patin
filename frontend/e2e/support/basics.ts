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
