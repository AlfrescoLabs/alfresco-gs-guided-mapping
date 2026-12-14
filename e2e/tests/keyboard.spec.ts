import { expect, Locator, Page, test } from '@playwright/test';
import { connectAndRead } from './steps';

test.skip(!!process.env.E2E_AI, 'runs with the stub AI');

/** Presses Tab until the locator has the focus. */
async function tabTo(page: Page, target: Locator, max = 300): Promise<void> {
  for (let i = 0; i < max; i++) {
    if (
      await target.evaluate((element) => element === document.activeElement || element.contains(document.activeElement))
    ) {
      return;
    }
    await page.keyboard.press('Tab');
  }
  throw new Error('Tab never reached the element');
}

test('ticking groups, the stepper and a card edit work with the keyboard only', async ({ page }) => {
  await connectAndRead(page);

  // Choose what to map: Tab to each group and tick it with Space.
  for (const name of ['Contract', 'Invoice', 'HR']) {
    const box = page.getByTestId('group-list').getByRole('checkbox', { name, exact: true });
    await tabTo(page, box);
    await page.keyboard.press('Space');
    await expect(box).toBeChecked();
  }

  // Stepper: Tab reaches the selected step header; the arrow keys move to the next one.
  await tabTo(page, page.getByRole('tab', { selected: true }));
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: /Review/ })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/review$/);
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);

  // Card edit: Invoice gets the target HR from the list of ticked groups, then Done.
  const invoice = page.getByTestId('mapping-card').nth(1);
  await expect(invoice.locator('h3')).toHaveText('Invoice');
  await tabTo(page, invoice.getByTestId('edit'));
  await page.keyboard.press('Enter');
  await tabTo(page, invoice.getByTestId('target'));
  await page.keyboard.press('ControlOrMeta+a');
  await page.keyboard.type('HR');
  // Wait for the filtered list; an arrow key before that picks an option of the old list.
  await expect(page.getByRole('listbox', { name: /Content type/ }).getByRole('option')).toHaveText(['HR']);
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(invoice.getByTestId('target')).toHaveValue('HR');
  await tabTo(page, invoice.getByTestId('done'));
  await page.keyboard.press('Enter');
  await expect(invoice.locator('h3')).toHaveText('HR');
  await expect(invoice.getByTestId('reason')).toHaveText('Edited by you');

  // Undo with the keyboard (the focus is not in a text field).
  await page.keyboard.press('Control+z');
  await expect(invoice.locator('h3')).toHaveText('Invoice');
});
