import { useState } from 'react';
import type { PaymentApi } from '../api/paymentApi';
import type { PaymentStatus } from '../types/payment';
import { describeError, randomKey, readRecord, waitForAudit } from './model';
import type { Feedback, NewPayment, RecordData, SimulatorProps } from './model';

export function usePayment({ onRefreshAccounts, onEnsureDemoAccounts }: SimulatorProps, api: PaymentApi, markManual: () => void) {
  const [record, setRecord] = useState<RecordData | null>(null);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<Feedback | null>(null);
  const ref = record?.details.payment.paymentReference;
  const expected = (record?.events.length ?? 0) + 1;

  async function perform(action: () => Promise<void>, manual = true) {
    if (manual) markManual();
    setBusy(true);
    setFeedback(null);
    try {
      await action();
    } catch (error) {
      setFeedback({ kind: 'error', text: describeError(error) });
    } finally {
      setBusy(false);
    }
  }

  async function sync(reference: string, message: string, count = 0) {
    const current = await readRecord(reference, api);
    setRecord(current);
    const latest = await waitForAudit(current, count, 12, api);
    setRecord(latest);
    setFeedback(latest.events.length < count
      ? { kind: 'info', text: message + ' Some audit events are still pending.' }
      : { kind: 'success', text: message });
  }

  function create(payload: NewPayment, key: string) {
    return perform(async () => {
      const result = await api.createPayment(payload, key);
      setRecord(null);
      await sync(result.data.paymentReference, result.replayed ? 'Replayed the existing payment.' : 'Payment created.', 1);
    });
  }

  function transition(status: PaymentStatus | 'RETRY', failureReason?: string) {
    if (!ref) return;
    return perform(async () => {
      const result = status === 'RETRY' ? await api.retryPayment(ref) :
        await api.updatePaymentStatus(ref, { status, failureReason });
      await sync(ref, `Payment status changed to ${result.data.status.toLowerCase()}.`, expected);
    });
  }

  function settle(sourceAccountNumber: string, destinationAccountNumber: string) {
    if (!ref) return;
    return perform(async () => {
      try {
        await api.settlePayment(ref, { sourceAccountNumber, destinationAccountNumber }, randomKey('settle'));
      } catch (error) {
        await readRecord(ref, api).then(setRecord, () => {});
        throw error;
      } finally {
        await onRefreshAccounts(api).catch(() => undefined);
      }
      await sync(ref, 'Payment settled.', expected);
    });
  }

  function reverse(tx: string) {
    if (!ref) return;
    return perform(async () => {
      const result = await api.reverseTransaction(tx, randomKey('reverse'));
      await onRefreshAccounts(api).catch(() => undefined);
      await sync(ref, `Refund recorded as ${result.data.transactionReference}.`);
    });
  }

  const refresh = () => ref && perform(() => sync(ref, 'Payment refreshed.'), false);
  const seed = () => perform(async () => { await onEnsureDemoAccounts(api); });

  return { record, setRecord, busy, feedback, setFeedback, create, transition, settle, reverse, refresh, seed };
}

export type PaymentActions = ReturnType<typeof usePayment>;
