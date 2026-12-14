import { expect, test } from '@playwright/test';
import { connectAndRead, shot, tickGroups } from './steps';

test('the AI helper suggests and changes mappings that show as AI changes', async ({ page, request }) => {
  const config = await (await request.get('/api/config')).json();
  const stub = config.ai?.provider === 'Stub AI';
  test.skip(!stub && !process.env.E2E_AI, 'needs the stub AI, or E2E_AI=1 with Docker Model Runner');
  test.setTimeout(stub ? 180_000 : 600_000);
  const answer = { timeout: stub ? 30_000 : 240_000 };

  await connectAndRead(page);
  await tickGroups(page, ['Contract', 'Invoice', 'HR']);
  await page.getByTestId('review-suggested').click();
  await expect(page.getByTestId('mapping-card')).toHaveCount(3);

  const helper = page.getByTestId('ai-helper');
  await expect(helper).toContainText(stub ? 'Stub AI' : 'Docker Model Runner');
  // The first opening asks the AI once for the ticked groups; wait for that answer, then send a chat message.
  await expect(helper.getByTestId('ai-turn')).toHaveCount(1, answer);
  await helper.getByTestId('ai-input').fill('Split contracts by country');
  await expect(helper.getByTestId('ai-send')).toBeEnabled(answer);
  await helper.getByTestId('ai-send').click();
  await expect(helper.getByTestId('ai-turn')).toHaveCount(3, answer);

  await expect(helper).not.toContainText('AI is not available');
  await shot(page, 'ai-helper');

  const aiCards = page.getByTestId('mapping-card').filter({ has: page.getByTestId('ai-marker') });
  if (stub) {
    // The stub answers the chat message with one added mapping for Contract.
    await expect(helper).toContainText('I added a mapping for the contracts from Spain.');
    await expect(aiCards).toHaveCount(1);
    await expect(aiCards.locator('h3')).toHaveText('Contract');
  }
  const count = await aiCards.count();
  for (let i = 0; i < count; i++) {
    await expect(aiCards.nth(i).getByTestId('badge')).toHaveText('Suggested');
  }
});
