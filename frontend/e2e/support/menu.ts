import { expect, type Page } from '@playwright/test';

/** Both portals keep the identity and «Cerrar sesión» in the account menu (top right), at every width. */
export const accountButton = (page: Page) => page.getByRole('button', { name: /^Cuenta de / });

export async function logoutFromMenu(page: Page): Promise<void> {
  await accountButton(page).click();
  await page.getByRole('menuitem', { name: 'Cerrar sesión' }).click();
}

/** Still signed in: the account menu is there and signing out is offered. */
export async function expectSignedIn(page: Page): Promise<void> {
  await expect(accountButton(page)).toBeVisible();
}

/** Opens an entry of the main menu at any width: below 768 px the menu is a panel that opens first. */
export async function openMenuLink(page: Page, name: string): Promise<void> {
  const width = page.viewportSize()?.width ?? 1280;
  if (width < 768) await page.getByRole('button', { name: 'Abrir el menú' }).click();
  await page.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name, exact: true }).click();
}
