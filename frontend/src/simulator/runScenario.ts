import { ApiError, type PaymentApi } from '../api/paymentApi';
import type { AccountResponse, PaymentEventType } from '../types/payment';
import type { Scenario } from './scenarios';
import { randomKey, readRecord, waitForAudit, type NewPayment, type RecordData, type SimulatorProps } from './model';

type Context = Omit<SimulatorProps, 'accounts'> & { api: PaymentApi; completeStep: (message: string) => void };
type Pair = Awaited<ReturnType<Context['onEnsureDemoAccounts']>>;

function check(condition: boolean, message: string) {
  if (!condition) throw new Error(message);
}

export async function expectConflict(request: Promise<unknown>, code: string) {
  try {
    await request;
  } catch (error) {
    if (error instanceof ApiError && error.status === 409 && error.problem.errorCode === code) return;
    throw error;
  }
  throw new Error(`The API accepted a request that should have failed with ${code}.`);
}

function payload(buyer: AccountResponse, amount: number, paymentMethod: NewPayment['paymentMethod']): NewPayment {
  return { customerId: buyer.customerCode, currency: buyer.currency, amount, paymentMethod, orderReference: randomKey('ORD') };
}

function route(from: AccountResponse, to: AccountResponse) {
  return { sourceAccountNumber: from.accountNumber, destinationAccountNumber: to.accountNumber };
}

function balance(accounts: AccountResponse[], target: AccountResponse) {
  const found = accounts.find(a => a.accountNumber === target.accountNumber);
  if (!found) throw new Error(`Could not refresh ${target.accountNumber}.`);
  return found.balance;
}

async function audit(api: PaymentApi, ref: string, types: PaymentEventType[], done: Context['completeStep']) {
  const expected = types.length;
  const record = await waitForAudit(await readRecord(ref, api), expected, 12, api);
  const count = record.events.length;
  if (count < expected) return { record, pending: `Received ${count} of ${expected} events. Check the event audit for updates.` };
  check(count === expected, `Expected ${expected} events but received ${count}.`);
  const received = new Set(record.events.filter(event => event.paymentReference === ref).map(event => event.eventType));
  check(types.every(type => received.has(type)), 'The audit is missing an expected payment event.');
  done(`${count} ${count === 1 ? 'event' : 'events'} recorded in the Kafka audit.`);
  return { record };
}

async function settlement({ buyer, merchant }: Pair, { api, completeStep: done, onRefreshAccounts }: Context) {
  done(`${buyer.customerName} → ${merchant.customerName}`);
  const { data: payment } = await api.createPayment(payload(buyer, 125, 'UPI'), randomKey('settle'));
  const ref = payment.paymentReference;
  done(`${ref} · $125.00`);
  const { data: tx } = await api.settlePayment(ref, route(buyer, merchant), randomKey('tx'));
  await onRefreshAccounts(api);
  const matches = (account: AccountResponse, type: string) => tx.entries.some(entry =>
    entry.entryType === type && entry.accountNumber === account.accountNumber &&
    entry.amount === payment.amount && entry.currency === payment.currency);
  check(tx.status === 'COMPLETED' && tx.entries.length === 2 && matches(buyer, 'DEBIT') && matches(merchant, 'CREDIT'),
    'Could not verify a matching debit and credit.');
  done('The buyer paid $125.00 and the merchant received $125.00.');
  return audit(api, ref, ['PAYMENT_CREATED', 'PAYMENT_SUCCEEDED'], done);
}

async function retry({ buyer }: Pair, { api, completeStep: done }: Context) {
  const { data } = await api.createPayment(payload(buyer, 85, 'CARD'), randomKey('retry'));
  const ref = data.paymentReference;
  done(ref);
  await api.updatePaymentStatus(ref, { status: 'PROCESSING' });
  await api.updatePaymentStatus(ref, { status: 'FAILED', failureReason: 'Upstream bank timeout' });
  done('The bank timed out on the first attempt.');
  await expectConflict(api.updatePaymentStatus(ref, { status: 'PROCESSING' }), 'INVALID_PAYMENT_STATE_TRANSITION');
  done('The API blocked the direct status change (409).');
  await api.retryPayment(ref);
  const result = await api.updatePaymentStatus(ref, { status: 'SUCCESS' });
  check(result.data.status === 'SUCCESS' && result.data.attemptCount === 2, 'Could not verify the second attempt.');
  return audit(api, ref, [
    'PAYMENT_CREATED', 'PAYMENT_PROCESSING', 'PAYMENT_FAILED', 'PAYMENT_RETRIED', 'PAYMENT_SUCCEEDED',
  ], done);
}

async function replay({ buyer }: Pair, { api, completeStep: done }: Context) {
  const key = randomKey('idem');
  const body = payload(buyer, 210, 'CARD');
  const first = await api.createPayment(body, key);
  const ref = first.data.paymentReference;
  check(first.status === 201, 'Expected a new payment.');
  done(ref);
  const second = await api.createPayment(body, key);
  check(second.status === 200 && second.replayed && second.data.paymentReference === ref,
    'The second request did not replay the original payment.');
  done('The API returned the same payment (200).');
  await expectConflict(api.createPayment({ ...body, amount: 999 }, key), 'IDEMPOTENCY_KEY_CONFLICT');
  done('The API rejected the changed amount (409).');
  return audit(api, ref, ['PAYMENT_CREATED'], done);
}

async function rollback({ buyer, merchant }: Pair, { api, completeStep: done, onRefreshAccounts }: Context) {
  const amount = Number((buyer.balance + 5000).toFixed(2));
  const { data } = await api.createPayment(payload(buyer, amount, 'WALLET'), randomKey('overdraw'));
  const ref = data.paymentReference;
  done(`Requested $${amount.toFixed(2)} from a wallet with $${buyer.balance.toFixed(2)}.`);
  await expectConflict(api.settlePayment(ref, route(buyer, merchant), randomKey('tx')), 'INSUFFICIENT_FUNDS');
  done('The API rejected the overdraw (409).');
  const after = await onRefreshAccounts(api);
  check([buyer, merchant].every(a => balance(after, a) === a.balance), 'A wallet balance changed.');
  done('Both balances stayed the same.');
  const record = await readRecord(ref, api);
  check(record.details.payment.status === 'CREATED' && record.details.ledgerTransactions.some(tx => tx.status === 'FAILED'),
    'Could not confirm the rollback and failed ledger entry.');
  done('The payment stayed open and the ledger recorded the failed attempt.');
  return { record };
}

async function burst({ buyer, merchant }: Pair, { api, completeStep: done, onRefreshAccounts }: Context) {
  if (merchant.balance < 100) {
    await api.deposit({ accountNumber: merchant.accountNumber, amount: 200 }, randomKey('deposit'));
  }
  done('Both wallets have enough funds.');
  const before = await onRefreshAccounts(api);
  const balances = [buyer, merchant].map(a => balance(before, a));
  done(`Buyer $${balances[0].toFixed(2)} · Merchant $${balances[1].toFixed(2)}`);
  const transfer = (from: AccountResponse, to: AccountResponse) =>
    api.transfer({ ...route(from, to), amount: 15 }, randomKey('transfer'));
  const results = await Promise.allSettled([1, 2, 3].flatMap(() => [
    transfer(buyer, merchant), transfer(merchant, buyer),
  ]));
  const after = await onRefreshAccounts(api);
  const count = results.filter(r => r.status === 'fulfilled' && r.value.data.status === 'COMPLETED').length;
  check(count === 6, `${count} of 6 transfers completed. Review the HTTP trace.`);
  done('All six transfers completed.');
  check([buyer, merchant].every((a, i) => balance(after, a) === balances[i]), 'The final balances differ.');
  done('Both wallets returned to their starting balances.');
  return { record: null };
}

const runners = { settlement, retry, replay, rollback, burst };

export async function runScenario(id: Scenario, context: Context): Promise<{ record: RecordData | null; pending?: string }> {
  const accounts = await context.onEnsureDemoAccounts(context.api);
  return runners[id](accounts, context);
}
