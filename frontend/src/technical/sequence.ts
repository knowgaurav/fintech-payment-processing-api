import type { PaymentResponse, WireTraceEntry } from '../types/payment';
import { type Inspection, successful, money } from './inspect';
import { type Phase } from './plan';

export interface Step {
  phase: Phase;
  call?: WireTraceEntry;
  result?: string;
  note?: string;
}

function phaseFor(call: WireTraceEntry): Phase {
  if (call.status === 409) {
    if (call.errorCode === 'INSUFFICIENT_FUNDS') return 'rollback';
    if (call.errorCode === 'IDEMPOTENCY_KEY_CONFLICT') return 'conflict';
    if (call.errorCode === 'INVALID_PAYMENT_STATE_TRANSITION') return 'blocked';
    if (call.errorCode === 'CUSTOMER_ALREADY_EXISTS') return 'accounts';
  }
  if (!successful(call)) return 'error';
  if (call.idempotencyReplayed) return 'replay';
  if (call.path.endsWith('/payments')) return 'create';
  if (call.path.endsWith('/retry')) return 'retry';
  if (call.path.endsWith('/status')) {
    const status = (call.responseBody as PaymentResponse).status;
    return status === 'PROCESSING' ? 'processing' : status === 'CANCELLED' ? 'cancelled' :
      status === 'FAILED' ? 'failed' : 'success';
  }
  if (call.path.includes('/settle-payment/')) return 'settle';
  if (call.path.endsWith('/reverse')) return 'reverse';
  if (call.path.endsWith('/transfer')) return 'transfer';
  if (call.path.endsWith('/deposit')) return 'deposit';
  return 'accounts';
}

export function sequence(data: Inspection): Step[] {
  const steps: Step[] = [];
  const writes = data.calls.filter(c => c.method !== 'GET');
  const walletReads = data.calls.filter(c => c.method === 'GET' && c.path.includes('/customers/'));
  if (walletReads.length && walletReads[0].index! < (writes[0]?.index ?? Infinity)) {
    const failure = walletReads.find(c => !successful(c) && c.status !== 404);
    steps.push(failure ? { phase: 'error', call: failure, result: String(failure.status), note: failure.path } :
      { phase: 'accounts', result: 'Lookup', note: 'Account snapshots' });
  }
  for (const call of writes) {
    const phase = phaseFor(call);
    const body = call.responseBody as Partial<PaymentResponse> | null;
    const result = call.status ? String(call.status) : 'Error';
    const note = call.errorCode || (body?.amount != null && body.currency
      ? [body.status, money(body.amount, body.currency)].join(' · ') : call.path);
    steps.push({ phase, call, result, note });
    if (phase === 'rollback') {
      const failed = data.txs.filter(tx => tx.status === 'FAILED');
      steps.push({ phase: 'failureAudit', result: failed.length ? 'Recorded' : 'Unverified',
        note: failed.at(-1)?.transactionReference });
    }
  }
  const reads = data.calls.filter(c => c.path.endsWith('/details'));
  if (reads.length || (walletReads.length && writes.length)) {
    steps.push({ phase: 'read', result: reads.length ? String(reads.at(-1)?.status) : 'Balances',
      note: data.payment?.paymentReference });
  }
  for (const call of data.calls.filter(c => c.method === 'GET' && !successful(c) && !walletReads.includes(c))) {
    steps.push({ phase: 'error', result: String(call.status), call, note: call.path });
  }
  if (data.payment || data.events.length) {
    steps.push({ phase: 'relay', result: 'Design', note: 'Asynchronous relay' });
    steps.push({ phase: 'consume', result: data.missing.length ? 'Pending' : String(data.events.length),
      note: data.events.length + ' consumed events' });
  }
  return steps;
}
