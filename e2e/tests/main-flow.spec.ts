import { expect, test } from '@playwright/test';
import Ajv2020 from 'ajv/dist/2020';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { card, choose, connectAndRead, group, renameGroup, shot, tickGroups } from './steps';

test.skip(!!process.env.E2E_AI, 'runs with the stub AI');

test('the main flow from connect to export', async ({ page }) => {
  // Step 1: add the repository and read the schema.
  await connectAndRead(page);
  await expect(page.getByTestId('tile-locations')).toContainText('5');
  await expect(page.getByTestId('tile-types')).toContainText('2');
  await expect(page.getByTestId('tile-properties')).toContainText('15');
  const labels = Number((await page.getByTestId('tile-labels').locator('.gm-tile-count').innerText()).replace('+', ''));
  expect(labels).toBeGreaterThanOrEqual(4);
  // Choose what to map: the stub AI proposes one group. Rename HR, then tick three groups.
  // User groups come first in the list, then AI groups, then rule groups.
  await expect(group(page, 'Contract EMEA').getByTestId('group-ai-badge')).toHaveText('Proposed by AI');
  await expect(page.getByTestId('groups-ai-unavailable')).toHaveCount(0);
  await expect(page.getByTestId('review-suggested')).toBeDisabled();
  await renameGroup(page, 'HR', 'HR document');
  await tickGroups(page, ['Contract', 'Invoice', 'HR document']);
  await shot(page, '1-connect');

  // Step 2: one suggestion per ticked group; accept all; edit Invoice into "Author = Lilian" for Contract.
  await page.getByTestId('review-suggested').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);
  await expect(page.locator('gm-mapping-card h3')).toHaveText(['HR document', 'Contract', 'Invoice']);
  await shot(page, '2-review');
  await page.getByTestId('accept-all').click();
  await expect(page.getByTestId('badge')).toHaveCount(0);

  const invoice = card(page, 'Invoice');
  await invoice.getByTestId('edit').click();
  await choose(page, invoice.getByTestId('from'), 'Property equals');
  await choose(page, invoice.getByTestId('source-property-select'), 'Author');
  await invoice.getByTestId('source-property-value').fill('Lilian');
  await invoice.getByTestId('target').fill('Contract');
  await page.getByRole('option', { name: 'Contract', exact: true }).click();
  await shot(page, '2-review-edit');
  await page.getByTestId('done').click();
  await expect(page.getByText('Edited by you')).toBeVisible();

  // Step 3: the edited mapping has exactly F1 (estimate) and F2 for Vendor, Amount and Invoice date.
  await page.getByTestId('to-export').click();
  const lilian = page.getByTestId('export-card').filter({ hasText: 'Author = Lilian' });
  await expect(lilian.getByTestId('export-flag')).toHaveCount(4);
  await expect(lilian.locator('[data-code="F1"]')).toHaveCount(1);
  await expect(lilian.locator('[data-code="F2"]')).toHaveCount(3);
  for (const property of ['Vendor', 'Amount', 'Invoice date']) {
    await expect(lilian).toContainText(`"${property}" belongs to the type Invoice, not Contract`);
  }
  await expect(page.getByTestId('export-card').filter({ hasText: 'No flags for this mapping.' })).toHaveCount(2);
  await expect(page.getByTestId('download')).toBeDisabled();
  await shot(page, '3-export-flags');

  for (let i = 0; i < 4; i++) {
    await lilian.getByTestId('action-accept-anyway').first().click();
    await expect(lilian.getByTestId('export-flag')).toHaveCount(3 - i);
  }

  // Back to step 2: the Invoice group has no card any more, and none comes back. Delete the edited mapping,
  // then download a clean file.
  await page.getByTestId('back').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);
  await expect(card(page, 'Invoice')).toHaveCount(0);
  await page.getByTestId('mapping-card').filter({ hasText: 'Author = Lilian' }).getByTestId('delete').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(2);
  await page.getByTestId('to-export').click();
  await expect(page.getByTestId('export-header')).toHaveText('2 mappings. No flags left.');
  await expect(page.getByTestId('download')).toBeEnabled();
  await shot(page, '3-export-clean');
  const [download] = await Promise.all([page.waitForEvent('download'), page.getByTestId('download').click()]);
  const file = JSON.parse(readFileSync(await download.path(), 'utf8'));

  const ajv = new Ajv2020({ strict: false, validateFormats: false });
  const schema = JSON.parse(readFileSync(path.resolve(__dirname, '../../schema/mapping.schema.json'), 'utf8'));
  const valid = ajv.validate(schema, file);
  expect(ajv.errors ?? []).toEqual([]);
  expect(valid).toBe(true);
  expect(file.mappings).toHaveLength(2);
});
