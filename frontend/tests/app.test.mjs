import { after, beforeEach, afterEach, test } from 'node:test';
import assert from 'node:assert/strict';
import { JSDOM } from 'jsdom';
import { createServer } from 'vite';
import { act, createElement } from 'react';
import { fixture } from './fixture.mjs';

const dom = new JSDOM('<div id="root"></div>', { url: 'http://localhost/' });
const { window } = dom;
Object.assign(globalThis, { window, document: window.document, FormData: window.FormData, IS_REACT_ACT_ENVIRONMENT: true });
window.HTMLDialogElement.prototype.showModal = function () { this.open = true; };
window.HTMLDialogElement.prototype.close = function () { this.open = false; };
const { createRoot } = await import('react-dom/client');
const vite = await createServer({
  server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
});
const { App } = await vite.ssrLoadModule('/src/App.tsx');
const { waitForAudit } = await vite.ssrLoadModule('/src/simulator/model.ts');
let root;
let api;

beforeEach(async () => {
  api = fixture();
  globalThis.fetch = api.fetch;
  root = createRoot(document.getElementById('root'));
  await act(async () => root.render(createElement(App)));
});
afterEach(async () => act(() => root.unmount()));
after(async () => { await vite.close(); window.close(); });

const query = selector => document.querySelector(selector);
const text = selector => query(selector)?.textContent;
function button(label) {
  return [...document.querySelectorAll('button')].find(b => !b.closest('[hidden]') && b.textContent.trim().startsWith(label));
}
async function click(label) {
  const target = button(label);
  assert.ok(target && !target.disabled, 'Expected enabled button: ' + label);
  await act(async () => target.click());
}

for (const name of ['Payment settlement', 'Failure and retry', 'Duplicate request', 'Insufficient funds', 'Concurrent transfers']) {
  test(name + ' previews without writing and passes all four checks', async () => {
    await click(name);
    assert.equal(text('.cover h2'), name);
    assert.ok(!api.calls.some(call => call.body));
    await click('Run scenario');
    assert.equal(text('.state'), 'Passed', text('.steps'));
    assert.equal(document.querySelectorAll('li.complete').length, 4);
    if (name === 'Concurrent transfers') {
      assert.equal(api.transactions.length, 6);
      assert.deepEqual(api.accounts.map(a => a.balance), [2500, 500]);
      assert.equal(query('.history'), null);
    }
    if (name === 'Duplicate request') {
      const posts = api.calls.filter(call => call.path === '/api/v1/payments');
      assert.equal(posts.length, 3);
      assert.equal(new Set(posts.map(p => p.key)).size, 1);
      assert.equal(api.events.length, 1);
    }
  });
}

test('a server error is not a successful rollback', async () => {
  globalThis.fetch = (path, options) => path.includes('settle-payment')
    ? Response.json({ detail: 'Unavailable' }, { status: 500 }) : api.fetch(path, options);
  await click('Insufficient funds');
  await click('Run scenario');
  assert.equal(text('.state'), 'Failed');
  assert.match(text('.steps'), /Unavailable/);
});

test('an accepted conflicting payload cannot pass the replay test', async () => {
  globalThis.fetch = (path, options) => options.body?.includes('"amount":999')
    ? Response.json({}, { status: 201 }) : api.fetch(path, options);
  await click('Duplicate request');
  await click('Run scenario');
  assert.equal(text('.state'), 'Failed');
  assert.match(text('.steps'), /IDEMPOTENCY_KEY_CONFLICT/);
});

test('polling preserves partial audit results after timeout', async () => {
  const partial = { details: { payment: { paymentReference: 'PAY-001' } }, events: [{ eventId: 'a' }] };
  assert.deepEqual(await waitForAudit(partial, 2, 0), partial);
});

test('manual controls follow payment state and survive navigation', async () => {
  await click('Manual');
  await click('Create payment');
  assert.ok(!button('Fail payment'));
  await click('Start processing');
  await click('Fail payment');
  assert.ok(!button('Settle payment'));
  await click('Retry payment');
  await click('Settle payment');
  assert.equal(text('.payment-summary .pill'), 'SUCCESS');
  assert.ok(!button('Start processing'));
  await click('Accounts & ledger');
  assert.match(text('main > section'), /2050[.]00 USD/);
  await click('Simulator');
  await click('Reverse');
  assert.equal(api.accounts[0].balance, 2500);
  assert.equal(button('Reverse'), undefined);
});

test('wire trace opens on demand and can be cleared', async () => {
  assert.equal(query('dialog').open, false);
  await click('HTTP trace');
  assert.ok(query('dialog').open);
  assert.ok(query('.request'));
  await click('Clear');
  assert.equal(query('.request'), null);
});

test('ledger validates deposits and audit can filter by reference', async () => {
  await click('Accounts & ledger');
  await click('Move funds');
  const amount = query('main > section input[name=amount]');
  amount.value = '-15';
  await click('Deposit funds');
  assert.equal(api.transactions.length, 0);
  amount.value = '15';
  await click('Deposit funds');
  assert.equal(api.accounts[0].balance, 2515);
  await click('Simulator');
  await click('Run scenario');
  await click('Event audit');
  assert.match(text('main > section'), /PAYMENT_SUCCEEDED/);
  const filter = query('[aria-label="Filter events by payment reference"]');
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(filter, 'PAY-404');
    filter.dispatchEvent(new window.Event('input', { bubbles: true }));
  });
  await click('Filter');
  assert.match(text('main > section'), /No events found/);
});

test('a fresh database can run a scenario without manual setup', async () => {
  api.accounts.length = 0;
  await click('Run scenario');
  assert.equal(text('.state'), 'Passed', text('.steps'));
  assert.equal(api.accounts.length, 2);
  assert.deepEqual(api.accounts.map(a => a.balance), [2375, 625]);
});

test('the correct event count with a missing event type fails the audit', async () => {
  globalThis.fetch = (path, options) => path.includes('/payment-events/payment/')
    ? Response.json([1, 2].map(id => ({ eventId: String(id), eventType: 'PAYMENT_CREATED', paymentReference: 'PAY-001' })))
    : api.fetch(path, options);
  await click('Run scenario');
  assert.equal(text('.state'), 'Failed');
  assert.match(text('.steps'), /missing an expected payment event/);
});

test('a delayed consumer leaves the last step pending, never passed', async t => {
  const schedule = globalThis.setTimeout;
  t.mock.method(globalThis, 'setTimeout', (callback, ms, ...args) =>
    schedule(callback, ms === 450 ? 0 : ms, ...args));
  globalThis.fetch = (path, options) => path.includes('/payment-events/payment/')
    ? Response.json([]) : api.fetch(path, options);
  await click('Run scenario');
  for (let i = 0; i < 50 && text('.state') === 'Running'; i++) {
    await act(async () => new Promise(resolve => schedule(resolve, 5)));
  }
  assert.equal(text('.state'), 'Audit pending');
  assert.equal(document.querySelectorAll('li.complete').length, 3);
});

test('a balance lookup failure cannot trigger new demo funding', async () => {
  globalThis.fetch = (path, options) => path.includes('/customers/CUST-SIM-01')
    ? Response.json({ detail: 'Service unavailable' }, { status: 503 }) : api.fetch(path, options);
  await click('Run scenario');
  assert.equal(text('.state'), 'Failed');
  assert.ok(!api.calls.some(call => call.body));
});

test('Technical previews table effects, captures settlement, and isolates calls from the drawer', async () => {
  await click('Technical');
  assert.match(text('.db-preview'), /outbox_events/);
  assert.ok(!api.calls.some(c => c.body));
  await click('Run scenario');
  assert.match(text('.sequence'), /Create payment/);
  assert.match(text('.db-changes'), /CREATED → SUCCESS/);
  assert.deepEqual([...document.querySelectorAll('.db-changes .num')].slice(-6).map(e => e.textContent),
    ['2500.00', '-125.00', '2375.00', '500.00', '+125.00', '625.00']);
  assert.equal(document.querySelectorAll('.ledger-diff').length, 1);
  await click('Kafka events');
  assert.match(text('.event-trail'), /PAYMENT_SUCCEEDED/);
  await click('HTTP calls');
  const count = document.querySelectorAll('.timed-call').length;
  await click('HTTP trace');
  await click('Clear');
  assert.equal(document.querySelectorAll('.timed-call').length, count);
});

test('guided rollback exposes the failed row and two unchanged wallets', async () => {
  await click('Insufficient funds');
  await click('Run scenario');
  await click('Technical');
  assert.match(text('.sequence'), /Roll back settlement/);
  assert.match(text('.sequence'), /Record failed transaction/);
  assert.match(text('.ledger-diff'), /FAILED/);
  assert.match(text('.ledger-diff'), /No debit or credit/);
  assert.equal(document.querySelectorAll('.db-changes tbody tr').length, 2);
  assert.equal(document.querySelectorAll('.db-changes td.credit, .db-changes td.debit').length, 0);
});

test('manual transitions persist across Technical and capture replay once', async () => {
  await click('Manual');
  await click('Create payment');
  await click('Create payment');
  await click('Start processing');
  await click('Technical');
  assert.match(text('.sequence'), /Replay original request/);
  assert.match(text('.db-changes'), /CREATED → PROCESSING/);
  assert.match(text('.db-changes'), /2 expected/);
});

test('six concurrent transfers show twelve entries and no Kafka delivery', async () => {
  await click('Concurrent transfers');
  await click('Run scenario');
  await click('Technical');
  assert.equal(document.querySelectorAll('.ledger-diff').length, 6);
  assert.equal(document.querySelectorAll('.ledger-diff > div').length, 12);
  assert.doesNotMatch(text('.sequence'), /Publish outbox events/);
});

test('saved lookup only reads data and reconstructs balances without a new payment', async () => {
  await click('Run scenario');
  const before = api.calls.length;
  await click('Technical');
  await click('Inspect saved payment');
  const field = query('[aria-label="Payment reference"]');
  await act(async () => {
    Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set.call(field, 'PAY-001');
    field.dispatchEvent(new window.Event('input', { bubbles: true }));
  });
  await click('Inspect');
  assert.deepEqual(api.calls.slice(before).map(c => c.path),
    ['/api/v1/payments/reference/PAY-001/details', '/api/v1/payment-events/payment/PAY-001']);
  assert.match(text('.db-changes'), /reconstructed/);
  assert.match(text('.db-changes'), /2500.00/);
});
