import { ApiError, paymentApi, type PaymentApi } from '../api/paymentApi';
import type { AccountResponse, ConsumedPaymentEventResponse, PaymentDetailResponse } from '../types/payment';

export interface SimulatorProps {
  accounts: AccountResponse[];
  onRefreshAccounts: (api?: PaymentApi) => Promise<AccountResponse[]>;
  onEnsureDemoAccounts: (api?: PaymentApi) => Promise<{ buyer: AccountResponse; merchant: AccountResponse }>;
}

export type NewPayment = Parameters<typeof paymentApi.createPayment>[0];
export type RecordData = { details: PaymentDetailResponse; events: ConsumedPaymentEventResponse[] };
export type Feedback = { kind: 'success' | 'error' | 'info'; text: string };

export function randomKey(prefix: string) {
  return `${prefix}-${crypto.randomUUID()}`;
}

export function describeError(error: unknown) {
  if (error instanceof ApiError && error.problem.errorCode) {
    return `${error.message} (${error.problem.errorCode})`;
  }
  return error instanceof Error ? error.message : String(error);
}

export async function readRecord(ref: string, api = paymentApi): Promise<RecordData> {
  const [details, events] = await Promise.all([
    api.getPaymentDetails(ref),
    api.getAuditEventsForPayment(ref),
  ]);
  return { details: details.data, events: events.data };
}

export async function waitForAudit(record: RecordData, count: number, retries = 12, api = paymentApi) {
  let events = record.events;
  for (let i = 0; i < retries && events.length < count; i++) {
    await new Promise(resolve => setTimeout(resolve, 450));
    try {
      events = (await api.getAuditEventsForPayment(record.details.payment.paymentReference, true)).data;
    } catch {
      // A temporary outage must not discard already confirmed events.
    }
  }
  return { ...record, events };
}
