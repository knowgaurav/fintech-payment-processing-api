import { money, type Inspection } from './inspect';

export function DatabaseChanges({ data }: { data: Inspection }) {
  const { balances, details, payment, txs, events, expectedEvents, transitions } = data;
  const statuses = transitions.length
    ? transitions.map(p => p.status)
    : events.slice().sort((a, b) => a.eventOccurredAt?.localeCompare(b.eventOccurredAt)).map(e => e.paymentStatus);
  if (payment && payment.status !== statuses.at(-1)) statuses.push(payment.status);

  return (
    <div className="db-changes">
      {balances.length > 0 && (
        <section>
          <h3>Account balances <code>accounts</code></h3>
          <div className="table-wrap">
            <table aria-label="Balance changes">
              <thead><tr><th>Account</th><th className="num">Before</th><th className="num">Change</th><th className="num">After</th></tr></thead>
              <tbody>{balances.map(({ account, before, after, currency }) => {
                const delta = before != null && after != null ? Math.round((after - before) * 100) / 100 : null;
                return (
                  <tr key={account}>
                    <td><code>{account}</code> {currency}</td>
                    <td className="num">{before?.toFixed(2) ?? '—'}</td>
                    <td className={`num ${delta ? delta > 0 ? 'credit' : 'debit' : ''}`}>
                      {delta != null && delta > 0 ? '+' : ''}{delta?.toFixed(2) ?? '—'}
                    </td>
                    <td className="num">{after?.toFixed(2) ?? '—'}</td>
                  </tr>
                );
              })}</tbody>
            </table>
          </div>
          <small>{balances.some(b => b.derived)
            ? 'Opening balances reconstructed from the signed entry and balance_after.'
            : 'First and last wallet snapshots for this run, including any demo funding. A dash means a snapshot is missing.'}</small>
        </section>
      )}
      {payment && (
        <section>
          <h3>Payment history <code>payments</code></h3>
          <p className="lifecycle">{statuses.join(' → ')}</p>
          <small>{payment.paymentReference} · {payment.orderReference} · {payment.paymentMethod} · {money(payment.amount, payment.currency)}</small>
          {details && <div className="attempt-list">
            <code>payment_attempts</code>
            {details.attempts.map(a => <p key={a.attemptNumber}>
              Attempt {a.attemptNumber} · <b>{a.status}</b>{a.failureReason && ' · ' + a.failureReason}
            </p>)}
          </div>}
        </section>
      )}
      <section>
        <h3>Ledger <code>ledger_transactions</code> <code>ledger_entries</code></h3>
        {!txs.length && <p>No ledger transaction returned for this flow yet.</p>}
        {txs.map(tx => (
          <div className="ledger-diff" key={tx.transactionReference}>
            <strong>{tx.transactionType} · {tx.status}</strong> <code>{tx.transactionReference}</code>
            {tx.failureReason && <p>{tx.failureReason}</p>}
            {!tx.entries.length && <p>No debit or credit entries.</p>}
            {tx.entries.map((e, i) => (
              <div key={e.id ?? i}>
                <b className={e.entryType === 'DEBIT' ? 'debit' : 'credit'}>{e.entryType}</b>
                <code>{e.accountNumber}</code><span>{money(e.amount, e.currency)}</span>
                <small>After {e.balanceAfter.toFixed(2)}</small>
              </div>
            ))}
          </div>
        ))}
      </section>
      {(payment || events.length > 0) && <section>
        <h3>Event persistence</h3>
        <p><code>outbox_events</code> · {expectedEvents.length ? expectedEvents.length + ' expected from accepted writes' : 'No new writes observed'}.
          {' '}The API does not expose outbox rows.</p>
        <p><code>consumed_payment_events</code> · {events.length} returned by the audit API.</p>
      </section>}
    </div>
  );
}
