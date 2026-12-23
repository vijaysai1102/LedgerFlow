import { expect, test, type Page } from '@playwright/test';

const DEMO_PASSWORD = process.env.DEMO_PASSWORD ?? 'LedgerFlow-demo-1';
const SCREENSHOTS = '../docs/screenshots';
const runId = Date.now().toString();

async function signIn(page: Page, email: string, password = DEMO_PASSWORD) {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
}

const openPage = (page: Page, name: string) => page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name }).click();
const capture = (page: Page, name: string) => page.screenshot({ path: `${SCREENSHOTS}/${name}.png` });

test.beforeEach(({ page }) => {
  page.on('pageerror', (error) => { throw error; });
});

test('a new customer registers, funds an account, sends money and is notified', async ({ page }) => {
  await page.goto('/register');
  await page.getByLabel('Full name').fill('Erin Example');
  await page.getByLabel('Email').fill(`erin-${runId}@example.test`);
  await page.getByLabel('Password').fill('erin-password-1');
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('heading', { name: 'Hello, Erin' })).toBeVisible();

  for (const nickname of ['Main', 'Savings pot']) {
    await page.getByRole('button', { name: 'Open account' }).click();
    await page.getByRole('dialog').getByLabel('Nickname').fill(nickname);
    await page.getByRole('dialog').getByRole('button', { name: 'Open account' }).click();
    await expect(page.getByRole('link', { name: new RegExp(nickname) })).toBeVisible();
  }
  const potNumber = await page.getByRole('link', { name: /Savings pot/ }).locator('.font-mono').innerText();

  await page.getByRole('link', { name: /Main/ }).click();
  await page.getByRole('button', { name: 'Deposit' }).click();
  await page.getByRole('dialog').getByLabel('Amount in USD').fill('250.75');
  await page.getByRole('dialog').getByRole('button', { name: 'Deposit' }).click();
  await expect(page.getByText(/Deposited \$250\.75/)).toBeVisible();

  await page.getByRole('main').getByRole('link', { name: 'Send money' }).click();
  await page.getByLabel('To account number').fill(potNumber);
  await page.getByLabel('Amount in USD').fill('50.25');
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await expect(page.getByRole('heading', { name: 'Check the details' })).toBeVisible();
  await page.getByRole('button', { name: 'Confirm and send' }).click();
  await expect(page.getByText('$50.25 sent')).toBeVisible();
  await page.getByRole('link', { name: 'View receipt' }).click();
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download receipt' }).click();
  expect((await download).suggestedFilename()).toMatch(/^LF-.*\.txt$/);

  await openPage(page, 'Overview');
  await expect(page.getByText('$200.50', { exact: true })).toBeVisible();
  await openPage(page, 'Notifications');
  await expect(async () => {
    await page.reload();
    await expect(page.getByText('Transfer sent')).toBeVisible({ timeout: 2000 });
  }).toPass({ timeout: 30_000 });
  await page.getByRole('button', { name: 'Mark as read' }).first().click();
});

test('a transfer above the balance is rejected and explained', async ({ page }) => {
  await signIn(page, 'bob@ledgerflow.test');
  const aliceNumber = '1000000001';
  await openPage(page, 'Send money');
  await page.getByLabel('To account number').fill(aliceNumber);
  await page.getByLabel('Amount in USD').fill('10000.01');
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await page.getByRole('button', { name: 'Confirm and send' }).click();
  await expect(page.getByRole('alert')).toContainText('above the limit');
  await expect(page.getByRole('button', { name: 'Confirm and send' })).toBeHidden();
});

test('the session survives a reload and ends at sign-out', async ({ page }) => {
  await signIn(page, 'alice@ledgerflow.test');
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Hello, Alice' })).toBeVisible();
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await page.goto('/transactions');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('an administrator reviews a flag and freezes and unfreezes an account', async ({ page }) => {
  await signIn(page, 'admin@ledgerflow.test');
  await openPage(page, 'Flagged');
  await page.getByLabel('Status').selectOption('OPEN');
  const review = page.getByRole('button', { name: /^Review LF-/ }).first();
  // A rerun against the same database may find no open flag left.
  await expect(review.or(page.getByText('Nothing is flagged'))).toBeVisible();
  if (await review.isVisible()) {
    await review.click();
    await page.getByRole('dialog').getByRole('button', { name: 'Start review' }).click();
    await expect(page.getByRole('dialog')).toBeHidden();
  }

  await openPage(page, 'Accounts');
  await page.getByLabel('Search').fill('erin');
  await page.getByRole('button', { name: /^Freeze/ }).first().click();
  await page.getByLabel('Reason for the audit log').fill('End-to-end test');
  await page.getByRole('button', { name: 'Freeze account' }).click();
  await page.getByRole('button', { name: /^Unfreeze/ }).first().click();
  await page.getByLabel('Reason for the audit log').fill('End-to-end test finished');
  await page.getByRole('button', { name: 'Unfreeze account' }).click();
  await expect(page.getByRole('button', { name: /^Unfreeze/ })).toHaveCount(0);
});

test('an auditor sees the log and a clean reconciliation', async ({ page }) => {
  await signIn(page, 'auditor@ledgerflow.test');
  await expect(page.getByRole('heading', { name: 'Audit log' })).toBeVisible();
  await expect(page.getByRole('cell', { name: /Account status changed/ }).first()).toBeVisible();
  await openPage(page, 'Reconciliation');
  await expect(page.getByText('The ledger balances. No differences were found.')).toBeVisible();
  await capture(page, 'reconciliation');
});

test('screens for the documentation', async ({ page }) => {
  await signIn(page, 'alice@ledgerflow.test');
  await expect(page.getByRole('table', { name: 'Transactions' })).toBeVisible();
  await capture(page, 'overview');
  await openPage(page, 'Transactions');
  await expect(page.getByRole('table', { name: 'Transactions' })).toBeVisible();
  await capture(page, 'transactions');
  await openPage(page, 'Spending');
  await expect(page.locator('.recharts-bar-rectangle').first()).toBeVisible();
  await page.waitForTimeout(1800); // Let the bars finish growing.
  await page.screenshot({ path: `${SCREENSHOTS}/spending.png`, fullPage: true });
  await openPage(page, 'Send money');
  await page.getByLabel('To account number').fill('1000000003');
  await page.getByLabel('Amount in USD').fill('42.00');
  await page.getByLabel('Description (optional)').fill('Dinner on Friday');
  await page.getByRole('button', { name: 'Review transfer' }).click();
  await expect(page.getByRole('heading', { name: 'Check the details' })).toBeVisible();
  await capture(page, 'transfer-confirmation');

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/');
  await expect(page.getByRole('table', { name: 'Transactions' })).toBeVisible();
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
  expect(overflow).toBe(0);
  await capture(page, 'overview-mobile');

  await page.setViewportSize({ width: 1360, height: 900 });
  await page.getByRole('button', { name: 'Sign out' }).click();
  await signIn(page, 'admin@ledgerflow.test');
  await page.mouse.move(700, 60); // Keep the pointer off the chart, so no tooltip covers it.
  await expect(page.locator('.recharts-bar-rectangle').first()).toBeVisible();
  await page.waitForTimeout(1800);
  await capture(page, 'admin-system');
  await openPage(page, 'Flagged');
  await expect(page.getByRole('table', { name: 'Flagged transactions' })).toBeVisible();
  await capture(page, 'admin-flags');
});
