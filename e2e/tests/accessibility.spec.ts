import AxeBuilder from '@axe-core/playwright';
import { expect, Page, test } from '@playwright/test';
import { card, connectAndRead, tickGroups } from './steps';

test.skip(!!process.env.E2E_AI, 'runs with the stub AI');

/** Serious and critical axe findings of the page, as short lines for the assertion message. */
async function violations(page: Page): Promise<string[]> {
  const result = await new AxeBuilder({ page }).analyze();
  return result.violations
    .filter((violation) => violation.impact === 'serious' || violation.impact === 'critical')
    .map((violation) => `${violation.id}: ${violation.nodes.map((node) => node.target.join(' ')).join(', ')}`);
}

test('each step has no serious or critical accessibility violations', async ({ page }) => {
  await connectAndRead(page);
  await expect(page.getByTestId('group-list')).toBeVisible();
  await tickGroups(page, ['Contract', 'Invoice', 'HR']);
  expect(await violations(page)).toEqual([]);

  // The rename field is part of the group list too.
  await page.getByTestId('group-list').getByRole('button', { name: 'Rename Staff', exact: true }).click();
  await expect(page.getByTestId('group-rename-input')).toBeVisible();
  expect(await violations(page)).toEqual([]);
  await page.getByTestId('group-rename-input').press('Escape');

  await page.getByTestId('review-suggested').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);
  await card(page, 'Invoice').getByTestId('edit').click();
  expect(await violations(page)).toEqual([]);

  await page.getByTestId('accept-all').click();
  await page.getByTestId('to-export').click();
  await expect(page.getByTestId('export-header')).toBeVisible();
  expect(await violations(page)).toEqual([]);
});

test('the add-repository dialog works with the keyboard only', async ({ page }) => {
  await page.goto('/connect');
  await page.getByTestId('repository').focus();
  await page.keyboard.press('Enter');
  await page.getByRole('option', { name: 'Add a repository...' }).focus();
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('dialog')).toBeVisible();
  await expect(page.getByTestId('name')).toBeFocused();
  // Wait for the opening animation; half-transparent text would fail the contrast check.
  await page.waitForFunction(() => document.getAnimations().length === 0);
  expect(await violations(page)).toEqual([]);
  await page.keyboard.press('Escape');
  await expect(page.getByRole('dialog')).toHaveCount(0);
});
