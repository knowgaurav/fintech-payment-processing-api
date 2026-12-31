import { useMemo, useState } from 'react';
import { createPaymentApi } from '../api/paymentApi';
import type { WireTraceEntry } from '../types/payment';

// The observer belongs to this simulator only. Navigation, global health checks and
// the HTTP drawer cannot mix unrelated requests into this transaction.
export function useFlowLog() {
  const [calls, setCalls] = useState<WireTraceEntry[]>([]);
  const [manual, setManual] = useState(false);
  const api = useMemo(() => createPaymentApi(entry => {
    setCalls(previous => {
      const ref = (entry.responseBody as { paymentReference?: string } | null)?.paymentReference;
      const newSession = entry.path === '/api/v1/payments' && ref && previous.some(c =>
        (c.path === entry.path && (c.responseBody as { paymentReference?: string } | null)?.paymentReference &&
          (c.responseBody as { paymentReference: string }).paymentReference !== ref) ||
        c.path.endsWith('/transfer'));
      return newSession ? [entry] : [...previous, entry].sort((a, b) => a.index! - b.index!);
    });
  }), []);

  function reset() {
    setCalls([]);
    setManual(false);
  }

  return { api, calls, reset, manual, markManual: () => setManual(true) };
}
