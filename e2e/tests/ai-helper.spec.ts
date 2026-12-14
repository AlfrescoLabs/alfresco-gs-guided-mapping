import { expect, test } from '@playwright/test';
import { connectAndRead, shot, tickGroups } from './steps';

test.skip(!process.env.E2E_AI, 'runs only with E2E_AI=1 (needs Docker Model Runner)');

test('the AI helper suggests and changes mappings that show as AI changes', async ({ page }) => {
  test.setTimeout(600_000);
  await connectAndRead(page);
  await tickGroups(page, ['Contract', 'Invoice', 'HR']);
  await page.getByTestId('review-suggested').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);

  const helper = page.getByTestId('ai-helper');
  await expect(helper).toContainText('Docker Model Runner');
  // The first opening asks the AI once for the ticked groups; wait for that answer, then send a chat message.
  await expect(helper.getByTestId('ai-turn')).toHaveCount(1, { timeout: 240_000 });
  await helper.getByTestId('ai-input').fill('Split contracts by country');
  await expect(helper.getByTestId('ai-send')).toBeEnabled({ timeout: 240_000 });
  await helper.getByTestId('ai-send').click();
  await expect(helper.getByTestId('ai-turn')).toHaveCount(3, { timeout: 240_000 });

  await expect(helper).not.toContainText('AI is not available');
  await shot(page, 'ai-helper');

  const aiCards = page.getByTestId('mapping-card').filter({ has: page.getByTestId('ai-marker') });
  const count = await aiCards.count();
  for (let i = 0; i < count; i++) {
    await expect(aiCards.nth(i).getByTestId('badge')).toHaveText('Suggested');
  }
});
