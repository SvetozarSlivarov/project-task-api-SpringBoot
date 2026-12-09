import { test, expect, Browser, Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
const password = 'Browser-test-password123';
const baseURL = process.env['E2E_BASE_URL'] || 'http://127.0.0.1:14200';
async function account(browser: Browser, name: string) {
  const context = await browser.newContext({ baseURL });
  const page = await context.newPage();
  const email =
    name.toLowerCase().replace(/[^a-z0-9]/g, '-') +
    '-' +
    Date.now() +
    '-' +
    Math.random().toString(36).slice(2, 7) +
    '@example.com';
  await page.goto('/register');
  await page.getByLabel('Display name', { exact: true }).fill(name);
  await page.getByLabel('Email', { exact: true }).fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByLabel('Confirm password').fill(password);
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page).toHaveURL(/\/login/);
  await page.getByLabel('Email', { exact: true }).fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await expect(page).toHaveURL(/\/projects$/);
  return { context, page, email };
}
async function project(page: Page, name = 'Website launch') {
  await page.goto('/projects/new');
  await page.getByLabel('Project name').fill(name);
  await page.getByLabel('Description', { exact: true }).fill('A shared plan for our next release.');
  await page.getByRole('button', { name: 'Create project', exact: true }).click();
  await expect(page).toHaveURL(/\/projects\/\d+\/overview/);
  return Number(page.url().match(/\/projects\/(\d+)/)![1]);
}
async function api(page: Page, method: string, path: string, data?: unknown, version?: number) {
  const token = await (await page.request.get('/api/csrf')).json();
  const response = await page.request.fetch('/api' + path, {
    method,
    data,
    headers: {
      [token.headerName]: token.token,
      ...(version !== undefined ? { 'If-Match': '"' + version + '"' } : {}),
    },
  });
  expect(response.ok(), await response.text()).toBeTruthy();
  return response.status() === 204 ? null : response.json();
}
async function select(page: Page, label: string, value: string) {
  await page.getByRole('combobox', { name: label, exact: true }).click();
  await page.getByRole('option', { name: value, exact: true }).click();
}

test('owner, member, and outsider complete the project workflow with author permissions', async ({
  browser,
}) => {
  const owner = await account(browser, 'Alice');
  const member = await account(browser, 'Bob');
  const outsider = await account(browser, 'Carol');
  const p = owner.page;
  const id = await project(p);
  await p.getByRole('link', { name: 'Team', exact: true }).click();
  await p.getByLabel('Member email').fill(member.email);
  await p.getByRole('button', { name: 'Find user' }).click();
  await expect(p.locator('.member-preview')).toContainText('Bob');
  await p.getByRole('button', { name: 'Add Member', exact: true }).click();
  await expect(p.locator('.member-row')).toHaveCount(2);
  await p.goto('/projects/' + id + '/tasks/new');
  await p.getByLabel('Task title').fill('Review the release');
  await p.getByLabel('Description', { exact: true }).fill('Check the release checklist.');
  await select(p, 'Priority', 'High');
  await select(p, 'Assignee', 'Bob');
  await p.getByLabel('Due date', { exact: true }).fill('2026-12-01');
  await p.getByRole('button', { name: 'Create task', exact: true }).click();
  await expect(p).toHaveURL(/\/tasks\/\d+$/);
  const taskUrl = new URL(p.url()).pathname;
  await expect(p.locator('.task-sidebar')).toContainText('Bob');
  await select(p, 'Status', 'In progress');
  await p.getByRole('button', { name: 'Apply status' }).click();
  await expect(p.locator('.task-detail-header')).toContainText('In progress');
  await member.page.goto(taskUrl);
  await expect(member.page.getByRole('link', { name: 'Settings', exact: true })).toHaveCount(0);
  await member.page.getByLabel('Add a comment').fill('Ready for review <script>alert(1)</script>');
  await member.page.getByRole('button', { name: 'Post comment' }).click();
  await expect(member.page.locator('.comment')).toContainText('<script>alert(1)</script>');
  await p.reload();
  await expect(p.locator('.comment')).toContainText('Ready for review');
  await expect(p.locator('.comment-actions')).toHaveCount(0);
  await member.page.getByRole('button', { name: 'Edit comment by Bob' }).click();
  await member.page.getByLabel('Edit comment', { exact: true }).fill('Reviewed and ready');
  await member.page.getByRole('button', { name: 'Save comment' }).click();
  await expect(member.page.locator('.comment')).toContainText('Reviewed and ready');
  await outsider.page.goto(taskUrl);
  await expect(outsider.page.getByRole('alert')).toContainText('unavailable');
  await expect(outsider.page.locator('.task-title')).toHaveCount(0);
  await p.goto('/projects/' + id + '/team');
  await p.getByRole('button', { name: 'Remove Bob', exact: true }).click();
  await p.getByRole('dialog').getByRole('button', { name: 'Remove member', exact: true }).click();
  await expect(p.locator('.member-row')).toHaveCount(1);
  await member.page.reload();
  await expect(member.page.getByRole('alert')).toContainText('unavailable');
  await p.goto(taskUrl);
  await expect(p.locator('.task-sidebar')).toContainText('Unassigned');
  await expect(p.locator('.comment')).toContainText('Bob');
  await select(p, 'Status', 'Done');
  await p.getByRole('button', { name: 'Apply status' }).click();
  await expect(p.locator('.task-detail-header')).toContainText('Done');
  await p.getByRole('link', { name: 'Overview', exact: true }).click();
  await expect(p.locator('.completion-value')).toHaveText('100%');
  await p.getByRole('link', { name: 'Settings', exact: true }).click();
  await p.getByLabel('Project name').fill('Website shipped');
  await p.getByRole('button', { name: 'Save changes' }).click();
  await expect(p.locator('.workspace-header')).toContainText('Website shipped');
  await p.getByRole('button', { name: 'Delete project', exact: true }).click();
  await p.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(p).toHaveURL(/\/projects$/);
  await owner.context.close();
  await member.context.close();
  await outsider.context.close();
});

test('task conflict review preserves drafts and uses the latest version only after confirmation', async ({
  browser,
}) => {
  const owner = await account(browser, 'Conflict Owner');
  const id = await project(owner.page, 'Concurrent work');
  const task = await api(owner.page, 'POST', '/projects/' + id + '/tasks', {
    title: 'Original task',
    priority: 'MEDIUM',
  });
  const route = '/projects/' + id + '/tasks/' + task.id + '/edit';
  const other = await owner.context.newPage();
  await owner.page.goto(route);
  await other.goto(route);
  await expect(other.getByLabel('Task title')).toHaveValue('Original task');
  await owner.page.getByLabel('Task title').fill('First saved update');
  await owner.page.getByRole('button', { name: 'Save changes' }).click();
  await expect(owner.page).toHaveURL(/\/tasks\/\d+$/);
  await other.getByLabel('Task title').fill('My preserved draft');
  await other.getByRole('button', { name: 'Save changes' }).click();
  await expect(other.getByRole('region', { name: 'Review changes' })).toContainText(
    'First saved update',
  );
  await expect(other.getByLabel('Task title')).toHaveValue('My preserved draft');
  await expect(other.getByRole('button', { name: 'Save changes' })).toBeDisabled();
  await other.getByRole('button', { name: 'Keep my draft and continue' }).click();
  await other.getByRole('button', { name: 'Save changes' }).click();
  await expect(other).toHaveURL(/\/tasks\/\d+$/);
  await expect(other.locator('.task-detail-header')).toContainText('My preserved draft');
  await other.getByRole('button', { name: 'Delete task', exact: true }).click();
  await other.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(other).toHaveURL(/\/tasks$/);
  await owner.context.close();
});

test('board totals and load more are correct beyond one page; filters survive a deep-link reload', async ({
  browser,
}) => {
  const owner = await account(browser, 'Board Owner');
  const p = owner.page;
  const id = await project(p, 'A busy project');
  for (let index = 0; index < 25; index++)
    await api(p, 'POST', '/projects/' + id + '/tasks', {
      title: 'Work item ' + String(index).padStart(2, '0'),
      priority: index === 0 ? 'HIGH' : 'MEDIUM',
      dueDate: index === 0 ? '2020-01-01' : null,
    });
  await p.goto('/projects/' + id + '/tasks?view=board&sort=title,asc');
  const todo = p.getByRole('region', { name: 'To do tasks', exact: true });
  await expect(todo.locator('.column-count')).toHaveText('25');
  await expect(todo.locator('.board-card')).toHaveCount(20);
  await todo.getByRole('button', { name: /Load more/ }).click();
  await expect(todo.locator('.board-card')).toHaveCount(25);
  await p.screenshot({ path: 'test-results/board-desktop.png', fullPage: true });
  const first = todo.locator('.board-card').first();
  await first.getByRole('combobox', { name: 'Move to' }).click();
  await p.getByRole('option', { name: 'In progress', exact: true }).click();
  await expect(todo.locator('.column-count')).toHaveText('24');
  await expect(
    p.getByRole('region', { name: 'In progress tasks' }).locator('.column-count'),
  ).toHaveText('1');
  await p.getByRole('button', { name: 'List', exact: true }).click();
  await p.getByLabel('Search tasks').fill('Work item 00');
  await expect(p).toHaveURL(/search=Work%20item%2000/);
  await expect(p.locator('tbody tr')).toHaveCount(1);
  await p.reload();
  await expect(p.getByLabel('Search tasks')).toHaveValue('Work item 00');
  await expect(p.locator('tbody tr')).toHaveCount(1);
  await expect(p.locator('tbody')).toContainText('Overdue');
  await owner.context.close();
});

test('multiple tabs recover shared cookies and all-device logout clears both sessions', async ({
  browser,
}) => {
  const owner = await account(browser, 'Session Owner');
  const id = await project(owner.page, 'Session recovery');
  const other = await owner.context.newPage();
  await other.goto('/projects/' + id + '/overview');
  await expect(other.getByRole('heading', { name: 'Session recovery', exact: true })).toBeVisible();
  const cookies = await owner.context.cookies();
  const access = cookies.find((cookie) => cookie.name === 'access_token')!;
  await owner.context.addCookies([{ ...access, expires: Math.floor(Date.now() / 1000) - 1 }]);
  await Promise.all([owner.page.reload(), other.reload()]);
  await expect(
    owner.page.getByRole('heading', { name: 'Session recovery', exact: true }),
  ).toBeVisible();
  await expect(other.getByRole('heading', { name: 'Session recovery', exact: true })).toBeVisible();
  await owner.page.getByRole('button', { name: 'Log out', exact: true }).click();
  await owner.page
    .getByRole('dialog')
    .getByRole('button', { name: 'Log out', exact: true })
    .click();
  await expect(owner.page).toHaveURL(/\/login/);
  await expect(other).toHaveURL(/\/login/);
  await expect(other.getByRole('heading', { name: 'Session recovery', exact: true })).toHaveCount(
    0,
  );
  await owner.context.close();
});

test('desktop and mobile flows have no serious accessibility violations or page overflow', async ({
  browser,
}) => {
  const owner = await account(browser, 'Accessible Owner');
  const p = owner.page;
  const id = await project(p, 'Accessible workspace');
  await api(p, 'POST', '/projects/' + id + '/tasks', { title: 'Prepare the release checklist', priority: 'HIGH', dueDate: '2026-12-01' });
  const review = await api(p, 'POST', '/projects/' + id + '/tasks', { title: 'Review the team’s feedback', priority: 'MEDIUM' });
  await api(p, 'PATCH', '/projects/' + id + '/tasks/' + review.id + '/status', { status: 'IN_REVIEW' }, review.version);
  await p.reload();
  await expect(p.getByRole('heading', { name: 'Project overview' })).toBeVisible();
  await expect(p.locator('.topbar')).toHaveCSS('display', 'flex');
  await expect(p.locator('.summary-grid')).toHaveCSS('display', 'grid');
  expect(
    (await new AxeBuilder({ page: p }).analyze()).violations.filter((v) =>
      ['critical', 'serious'].includes(v.impact || ''),
    ),
  ).toEqual([]);
  await p.screenshot({ path: 'test-results/overview-desktop.png', fullPage: true });
  await p.setViewportSize({ width: 390, height: 844 });
  await p.goto('/projects/' + id + '/tasks?view=board');
  await expect(p.getByRole('heading', { name: 'Tasks', exact: true })).toBeVisible();
  await expect(p.locator('.board-card')).toHaveCount(2);
  expect(await p.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
  expect(
    (await new AxeBuilder({ page: p }).analyze()).violations.filter((v) =>
      ['critical', 'serious'].includes(v.impact || ''),
    ),
  ).toEqual([]);
  await p.screenshot({ path: 'test-results/board-mobile.png', fullPage: true });
  await p.goto('/account');
  await expect(p.getByRole('heading', { name: 'My profile' })).toBeVisible();
  await owner.context.close();
});

test('comments paginate oldest first and support explicit conflict review and deletion', async ({
  browser,
}) => {
  const owner = await account(browser, 'Discussion Owner');
  const p = owner.page;
  const id = await project(p, 'Long discussion');
  const task = await api(p, 'POST', '/projects/' + id + '/tasks', {
    title: 'Discuss the plan',
    priority: 'MEDIUM',
  });
  for (let i = 0; i < 23; i++)
    await api(p, 'POST', '/projects/' + id + '/tasks/' + task.id + '/comments', {
      content: 'Update ' + String(i).padStart(2, '0'),
    });
  const route = '/projects/' + id + '/tasks/' + task.id;
  await p.goto(route);
  await expect(p.locator('.comment')).toHaveCount(20);
  await expect(p.locator('.comment').first()).toContainText('Update 00');
  await p.getByRole('button', { name: 'Next page' }).click();
  await expect(p.locator('.comment')).toHaveCount(3);
  await expect(p.locator('.comment').last()).toContainText('Update 22');
  await p.getByLabel('Add a comment').fill('Latest update');
  await p.getByRole('button', { name: 'Post comment' }).click();
  await expect(p.locator('.comment').last()).toContainText('Latest update');
  const other = await owner.context.newPage();
  await other.goto(route);
  await other.getByRole('button', { name: 'Next page' }).click();
  await expect(other.locator('.comment').last()).toContainText('Latest update');
  await p
    .locator('.comment')
    .last()
    .getByRole('button', { name: 'Edit comment by Discussion Owner' })
    .click();
  await other
    .locator('.comment')
    .last()
    .getByRole('button', { name: 'Edit comment by Discussion Owner' })
    .click();
  await p.getByLabel('Edit comment', { exact: true }).fill('Saved by the first tab');
  await p.getByRole('button', { name: 'Save comment' }).click();
  await expect(p.locator('.comment').last()).toContainText('Saved by the first tab');
  await other.getByLabel('Edit comment', { exact: true }).fill('Second tab draft');
  await other.getByRole('button', { name: 'Save comment' }).click();
  await expect(other.getByRole('region', { name: 'Review changes' })).toContainText(
    'Saved by the first tab',
  );
  await expect(other.getByLabel('Edit comment', { exact: true })).toHaveValue('Second tab draft');
  await other.getByRole('button', { name: 'Keep my draft and continue' }).click();
  await other.getByRole('button', { name: 'Save comment' }).click();
  await expect(other.locator('.comment').last()).toContainText('Second tab draft');
  await other
    .locator('.comment')
    .last()
    .getByRole('button', { name: 'Delete comment by Discussion Owner' })
    .click();
  await other.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(other.locator('.comment')).toHaveCount(3);
  await owner.context.close();
});

test('all-device logout revokes a separate browser session; account switches clear private projects', async ({
  browser,
}) => {
  const owner = await account(browser, 'Device Owner');
  const id = await project(owner.page, 'Private first account');
  const secondDevice = await browser.newContext({ baseURL });
  const devicePage = await secondDevice.newPage();
  await devicePage.goto('/login');
  await devicePage.getByLabel('Email', { exact: true }).fill(owner.email);
  await devicePage.getByLabel('Password', { exact: true }).fill(password);
  await devicePage.getByRole('button', { name: 'Log in', exact: true }).click();
  await expect(devicePage).toHaveURL(/\/projects$/);
  await devicePage.goto('/projects/' + id + '/overview');
  await expect(devicePage.getByRole('heading', { name: 'Private first account' })).toBeVisible();
  await owner.page.getByRole('button', { name: 'Log out', exact: true }).click();
  await owner.page
    .getByRole('dialog')
    .getByRole('button', { name: 'Log out', exact: true })
    .click();
  await expect(owner.page).toHaveURL(/\/login/);
  await devicePage.reload();
  await expect(devicePage).toHaveURL(/\/login/);
  await expect(devicePage.getByRole('heading', { name: 'Private first account' })).toHaveCount(0);
  const member = await account(browser, 'Other Account');
  await owner.page.getByLabel('Email', { exact: true }).fill(member.email);
  await owner.page.getByLabel('Password', { exact: true }).fill(password);
  await owner.page.getByRole('button', { name: 'Log in', exact: true }).click();
  await expect(owner.page).toHaveURL(/\/projects$/);
  await expect(owner.page.locator('.project-card')).toHaveCount(0);
  expect(await owner.page.evaluate(() => localStorage.length)).toBe(0);
  await owner.context.close();
  await member.context.close();
  await secondDevice.close();
});

test('task edits preserve input on transport failure and calendar filters use the server values', async ({
  browser,
}) => {
  const owner = await account(browser, 'Filter Owner');
  const p = owner.page;
  const id = await project(p, 'Precise filters');
  const task = await api(p, 'POST', '/projects/' + id + '/tasks', {
    title: 'Literal %_ title',
    priority: 'HIGH',
    dueDate: '2020-03-29',
  });
  await api(p, 'POST', '/projects/' + id + '/tasks', {
    title: 'Different task',
    priority: 'LOW',
    dueDate: '2020-03-28',
  });
  await p.goto(
    '/projects/' +
      id +
      '/tasks?search=%25_&priority=HIGH&dueDateFrom=2020-03-29&dueDateTo=2020-03-29&overdue=true&sort=dueDate,asc',
  );
  await expect(p.locator('tbody tr')).toHaveCount(1);
  await expect(p.locator('tbody')).toContainText('2020-03-29');
  await p.goto('/projects/' + id + '/tasks/' + task.id + '/edit');
  await expect(p.getByLabel('Task title')).toHaveValue('Literal %_ title');
  await p.getByLabel('Task title').fill('Preserved after network failure');
  await p.route('**/api/projects/' + id + '/tasks/' + task.id, (route) =>
    route.request().method() === 'PUT' ? route.abort('failed') : route.continue(),
  );
  await p.getByRole('button', { name: 'Save changes' }).click();
  await expect(p.getByRole('alert')).toContainText('could not be reached');
  await expect(p.getByLabel('Task title')).toHaveValue('Preserved after network failure');
  await p.unroute('**/api/projects/' + id + '/tasks/' + task.id);
  await p.getByRole('button', { name: 'Save changes' }).click();
  await expect(p).toHaveURL(/\/tasks\/\d+$/);
  await owner.context.close();
});

test('tabs without Web Locks recover a shared refresh cookie after concurrent expiry', async ({
  browser,
}) => {
  const owner = await account(browser, 'Fallback Owner');
  const id = await project(owner.page, 'Fallback recovery');
  await owner.context.addInitScript(() =>
    Object.defineProperty(navigator, 'locks', { value: undefined }),
  );
  const other = await owner.context.newPage();
  await other.goto('/projects/' + id + '/overview');
  await expect(
    other.getByRole('heading', { name: 'Fallback recovery', exact: true }),
  ).toBeVisible();
  const access = (await owner.context.cookies()).find((cookie) => cookie.name === 'access_token')!;
  await owner.context.addCookies([{ ...access, expires: Math.floor(Date.now() / 1000) - 1 }]);
  await Promise.all([owner.page.reload(), other.reload()]);
  await expect(
    owner.page.getByRole('heading', { name: 'Fallback recovery', exact: true }),
  ).toBeVisible();
  await expect(
    other.getByRole('heading', { name: 'Fallback recovery', exact: true }),
  ).toBeVisible();
  await owner.context.close();
});
