import { expect, Page } from '@playwright/test';
import path from 'node:path';

export const REPOSITORY_URL = process.env.E2E_REPOSITORY_URL ?? 'http://alfresco:8080';
const SHOTS = process.env.E2E_SCREENSHOTS;

export async function shot(page: Page, name: string): Promise<void> {
  if (SHOTS) {
    await page.screenshot({ path: path.join(SHOTS, `${name}.png`), fullPage: true });
  }
}

export async function choose(page: Page, select: ReturnType<Page['locator']>, option: string): Promise<void> {
  // A click on the form field opens the select, as a user's click on its label does.
  await select.locator('xpath=ancestor::mat-form-field[1]').click();
  await page.getByRole('option', { name: option, exact: true }).click();
}

export function card(page: Page, title: string) {
  return page.getByTestId('mapping-card').filter({ has: page.locator('h3', { hasText: new RegExp(`^${title}$`) }) });
}

/** Adds the seeded repository and reads its schema (the Connect step). */
export async function connectAndRead(page: Page): Promise<void> {
  await page.goto('/connect');
  await page.getByTestId('repository').click();
  await page.getByTestId('add-repository').click();
  await page.getByTestId('name').fill('Acme Alfresco');
  await page.getByTestId('base-url').fill(REPOSITORY_URL);
  await page.getByTestId('username').fill('admin');
  await page.getByTestId('password').fill('admin');
  if (REPOSITORY_URL.startsWith('http://')) {
    await page.getByTestId('insecure').click();
  }
  await page.getByTestId('save').click();
  await expect(page.getByTestId('product')).toContainText('Alfresco Content Services');
  await page.getByTestId('read').click();
  await expect(page.getByTestId('tile-types')).toContainText('2');
}

/** The row of a group in the "Choose what to map" list. */
export function group(page: Page, name: string) {
  return page.getByTestId('group').filter({ has: page.getByRole('checkbox', { name, exact: true }) });
}

/** Ticks the groups in the given order. */
export async function tickGroups(page: Page, names: string[]): Promise<void> {
  for (const name of names) {
    const box = page.getByTestId('group-list').getByRole('checkbox', { name, exact: true });
    await box.check();
    await expect(box).toBeChecked();
  }
}

/** Renames a group with its Rename button and Enter. */
export async function renameGroup(page: Page, from: string, to: string): Promise<void> {
  await page
    .getByTestId('group-list')
    .getByRole('button', { name: `Rename ${from}`, exact: true })
    .click();
  const input = page.getByTestId('group-rename-input');
  await input.fill(to);
  await input.press('Enter');
  await expect(page.getByTestId('group-list').getByRole('checkbox', { name: to, exact: true })).toBeVisible();
}
