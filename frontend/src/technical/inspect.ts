import type {
  AccountResponse, ConsumedPaymentEventResponse, LedgerTransactionResponse, PaymentDetailResponse,
  PaymentResponse, WireTraceEntry,
} from '../types/payment';

export const successful = (c: WireTraceEntry) => c.status >= 200 && c.status < 300;
export const money = (amount: number, currency: string) => amount.toFixed(2) + ' ' + currency;
export const time = (iso?: string) => iso && Number.isFinite(Date.parse(iso)) ? new Date(iso).toISOString().slice(11, 23) : '—';

export interface BalanceChange {
  account: string;
  currency: string;
  before?: number;
  after?: number;
  derived: boolean;
}

export function inspect(calls: WireTraceEntry[]) {
  const transactions = new Map<string, LedgerTransactionResponse>();
  const snapshots = new Map<string, AccountResponse[]>();
  const touched = new Set<string>();
  let details: PaymentDetailResponse | undefined;
  let payment: PaymentResponse | undefined;
  let events: ConsumedPaymentEventResponse[] = [];
  const transitions: PaymentResponse[] = [];
  const expectedEvents: string[] = [];
  const snapshot = (account: AccountResponse) => {
    snapshots.set(account.accountNumber, [...(snapshots.get(account.accountNumber) ?? []), account]);
  };

  for (const call of calls) {
    const body = call.requestBody as Partial<LedgerTransactionResponse> | undefined;
    if (body?.sourceAccountNumber) touched.add(body.sourceAccountNumber);
    if (body?.destinationAccountNumber) touched.add(body.destinationAccountNumber);
    if (!successful(call)) continue;
    if (call.path.includes('/customers/') && call.method === 'GET') {
      (call.responseBody as { accounts: AccountResponse[] }).accounts.forEach(snapshot);
    } else if (call.path === '/api/v1/accounts') {
      const account = call.responseBody as AccountResponse;
      snapshot(account);
      touched.add(account.accountNumber);
    } else if (call.path.endsWith('/details')) {
      details = call.responseBody as PaymentDetailResponse;
      payment = details.payment;
      for (const tx of details.ledgerTransactions) transactions.set(tx.transactionReference, tx);
    } else if (call.path.includes('/payment-events/payment/')) {
      events = call.responseBody as ConsumedPaymentEventResponse[];
    } else if (call.path.includes('/transactions/')) {
      const tx = call.responseBody as LedgerTransactionResponse;
      transactions.set(tx.transactionReference, tx);
      if (tx.transactionType === 'PAYMENT_SETTLEMENT' && !call.idempotencyReplayed) expectedEvents.push('PAYMENT_SUCCEEDED');
    } else if (call.path.includes('/payments') && call.method !== 'GET') {
      payment = call.responseBody as PaymentResponse;
      if (!call.idempotencyReplayed) {
        transitions.push(payment);
        const type = call.path.endsWith('/retry') ? 'RETRIED' : payment.status === 'SUCCESS' ? 'SUCCEEDED' : payment.status;
        expectedEvents.push('PAYMENT_' + type);
      }
    }
  }
  const txs = [...transactions.values()];
  const entries = txs.flatMap(tx => tx.entries);
  for (const e of entries) touched.add(e.accountNumber);

  const balances: BalanceChange[] = [];
  for (const account of touched) {
    const readings = snapshots.get(account) ?? [];
    const rows = entries.filter(e => e.accountNumber === account);
    const first = rows[0];
    // Never infer commit order from parallel request timing. For a single entry,
    // balance_after and the signed amount are enough to reconstruct its opening value.
    if (readings.length > 1) {
      balances.push({ account, before: readings[0].balance, after: readings.at(-1)?.balance,
        currency: readings[0].currency, derived: false });
    } else if (rows.length === 1) {
      const delta = first.entryType === 'DEBIT' ? -first.amount : first.amount;
      balances.push({ account, before: first.balanceAfter - delta, after: first.balanceAfter,
        currency: first.currency, derived: true });
    } else if (first || readings.length) {
      balances.push({ account, currency: first?.currency ?? readings[0].currency, derived: false });
    }
  }
  const available = events.filter(e => e.paymentReference === payment?.paymentReference).map(e => e.eventType);
  const missing = expectedEvents.filter(type => {
    const index = available.findIndex(event => type === event);
    if (index === -1) return true;
    available.splice(index, 1);
    return false;
  });
  return { calls, payment, details, events, txs, balances, entries, transitions, expectedEvents, missing };
}

export type Inspection = ReturnType<typeof inspect>;
