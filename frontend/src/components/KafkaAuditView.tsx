import { useCallback, useEffect, useState } from 'react';
import { RefreshCw, Search } from 'lucide-react';
import { ApiError, paymentApi } from '../api/paymentApi';
import type { ConsumedPaymentEventResponse } from '../types/payment';

import { pillClass } from './Status';

export function KafkaAuditView() {
  const [events, setEvents] = useState<ConsumedPaymentEventResponse[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [filterRef, setFilterRef] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const fetchEvents = useCallback(async (refFilter: string) => {
    setLoading(true);
    setError(null);
    try {
      if (refFilter.trim()) {
        const res = await paymentApi.getAuditEventsForPayment(refFilter.trim());
        setEvents(res.data);
        setTotalElements(res.data.length);
      } else {
        const res = await paymentApi.getAllAuditEvents(0, 30);
        setEvents(res.data.content);
        setTotalElements(res.data.totalElements);
      }
    } catch (err) {
      setEvents([]);
      setTotalElements(0);
      setError(err instanceof ApiError ? err.message : String(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void fetchEvents('');
  }, [fetchEvents]);

  return (
    <>
      <div className="stage-header">
        <div>
          <h1>Event audit</h1>
          <p>
            Review payment events delivered through Kafka.
          </p>
        </div>
        <button
          type="button"
          className="btn btn-secondary"
          disabled={loading}
          onClick={() => void fetchEvents(filterRef)}
        >
          <RefreshCw size={14} />
          Refresh
        </button>
      </div>

      {error && <div className="banner banner-error">{error}</div>}

      <section className="panel">
        <div className="panel-header">
          <div>
            <h2 className="panel-title">Consumed events ({totalElements})</h2>
            <p className="panel-subtitle">Showing up to 30 recent events. Search by payment reference for the full history.</p>
          </div>

          <form
            className="input-row"
            onSubmit={(e) => {
              e.preventDefault();
              void fetchEvents(filterRef);
            }}
          >
            <input
              className="input mono"
              style={{ width: 220 }}
              value={filterRef}
              onChange={(e) => setFilterRef(e.target.value)}
              placeholder="Filter by PAY-..."
              aria-label="Filter events by payment reference"
            />
            <button disabled={loading} type="submit" className="btn btn-primary btn-sm">
              <Search size={13} />
              Filter
            </button>
          </form>
        </div>

        {error ? null : events.length === 0 ? (
          <div className="empty-state">
            {loading ? 'Loading events…' : 'No events found. Check the payment reference or run a scenario.'}
          </div>
        ) : (
          <div className="table-wrap">
            <table className="ledger-table">
              <thead>
                <tr>
                  <th>Event type</th>
                  <th>Payment ref</th>
                  <th>Order ref</th>
                  <th>Status</th>
                  <th className="num">Amount</th>
                  <th>Attempt</th>
                  <th>Kafka offset</th>
                  <th>Event ID</th>
                </tr>
              </thead>
              <tbody>
                {events.map((evt) => (
                  <tr key={evt.eventId}>
                    <td className="mono">{evt.eventType}</td>
                    <td className="mono">{evt.paymentReference}</td>
                    <td className="mono">{evt.orderReference}</td>
                    <td>
                      <span className={pillClass(evt.paymentStatus)}>{evt.paymentStatus}</span>
                    </td>
                    <td className="num">
                      {evt.amount.toFixed(2)} {evt.currency}
                    </td>
                    <td className="mono">#{evt.attemptNumber}</td>
                    <td className="mono">
                      {evt.topic}[{evt.kafkaPartition ?? 0}]@{evt.kafkaOffset ?? 0}
                    </td>
                    <td className="mono" style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
                      {evt.eventId.slice(0, 12)}...
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </>
  );
}
