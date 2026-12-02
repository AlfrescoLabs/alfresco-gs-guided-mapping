import { expect, Locator, Page, test } from '@playwright/test';
import { connectAndRead } from './steps';

test.skip(!!process.env.E2E_AI, 'runs without AI');

/** Presses Tab until the locator has the focus. */
async function tabTo(page: Page, target: Locator, max = 300): Promise<void> {
  for (let i = 0; i < max; i++) {
    if (await target.evaluate((element) => element === document.activeElement || element.contains(document.activeElement))) {
      return;
    }
    await page.keyboard.press('Tab');
  }
  throw new Error('Tab never reached the element');
}

test('stepper and a card edit work with the keyboard only', async ({ page }) => {
  await connectAndRead(page);

  // Stepper: Tab reaches the selected step header; the arrow keys move to the next one.
  await tabTo(page, page.getByRole('tab', { selected: true }));
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: /Review/ })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/review$/);
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);

  // Card edit: Invoice gets the target HR document, then Done.
  const invoice = page.getByTestId('mapping-card').nth(1);
  await tabTo(page, invoice.getByTestId('edit'));
  await page.keyboard.press('Enter');
  await tabTo(page, invoice.getByTestId('target'));
  await page.keyboard.press('Enter');
  await expect(page.getByRole('listbox', { name: /Content type/ })).toBeVisible();
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(invoice.getByTestId('target')).toContainText('HR document');
  await tabTo(page, invoice.getByTestId('done'));
  await page.keyboard.press('Enter');
  await expect(invoice.locator('h3')).toHaveText('HR document');
  await expect(invoice.getByTestId('reason')).toHaveText('Edited by you');

  // Undo with the keyboard (the focus is not in a text field).
  await page.keyboard.press('Control+z');
  await expect(invoice.locator('h3')).toHaveText('Invoice');
});
