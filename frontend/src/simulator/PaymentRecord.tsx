import type { PaymentActions } from './usePayment';
import { pillClass } from '../components/Status';

export function PaymentRecord({ record, busy, reverse }: PaymentActions) {
  if (!record) return null;
  const { details, events } = record;
  return (
    <details className="panel history">
      <summary>Payment record · {details.payment.paymentReference}</summary>
      <div className="two-col">
        <div>
          <h3>Attempt history</h3>
          <div className="table-wrap">
            <table className="ledger-table">
              <thead>
                <tr>
                  <th>Attempt</th>
                  <th>Status</th>
                  <th>Failure reason</th>
                </tr>
              </thead>
              <tbody>
                {details.attempts.map((att) => (
                  <tr key={att.id}>
                    <td className="mono">#{att.attemptNumber}</td>
                    <td>
                      <span className={pillClass(att.status)}>{att.status}</span>
                    </td>
                    <td>{att.failureReason ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        <div>
          <h3>
            Kafka audit trail ({events.length} consumed)
          </h3>
          {events.length === 0 ? (
            <div className="empty-state">No events received yet. Refresh the payment to check again.</div>
          ) : (
            <div className="table-wrap">
              <table className="ledger-table">
                <thead>
                  <tr>
                    <th>Event type</th>
                    <th>Status</th>
                    <th>Offset</th>
                  </tr>
                </thead>
                <tbody>
                  {events.map((evt) => (
                    <tr key={evt.eventId}>
                      <td className="mono">{evt.eventType}</td>
                      <td>
                        <span className={pillClass(evt.paymentStatus)}>{evt.paymentStatus}</span>
                      </td>
                      <td className="mono">
                        p{evt.kafkaPartition ?? 0}:{evt.kafkaOffset ?? 0}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>

      {details.ledgerTransactions.length > 0 && (
        <div style={{ marginTop: 16 }}>
          <h3>Ledger transactions</h3>
          <div className="table-wrap">
            <table className="ledger-table">
              <thead>
                <tr>
                  <th>Transaction ref</th>
                  <th>Type</th>
                  <th>Status</th>
                  <th className="num">Amount</th>
                  <th>Entries / failure reason</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {details.ledgerTransactions.map((tx) => (
                  <tr key={tx.transactionReference}>
                    <td className="mono">{tx.transactionReference}</td>
                    <td className="mono">{tx.transactionType}</td>
                    <td>
                      <span className={pillClass(tx.status)}>{tx.status}</span>
                    </td>
                    <td className="num">
                      {tx.amount.toFixed(2)} {tx.currency}
                    </td>
                    <td className="mono" style={{ fontSize: 12 }}>
                      {tx.status === 'FAILED'
                        ? tx.failureReason
                        : tx.entries
                            .map((e) => `${e.entryType} ${e.accountNumber} -> ${e.balanceAfter.toFixed(2)}`)
                            .join(' | ')}
                    </td>
                    <td>
                      {tx.status === 'COMPLETED' && tx.transactionType !== 'REFUND' && tx.sourceAccountNumber && tx.destinationAccountNumber ? (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          disabled={busy}
                          onClick={() => reverse(tx.transactionReference)}
                        >
                          Reverse
                        </button>
                      ) : (
                        '—'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </details>
  );
}
