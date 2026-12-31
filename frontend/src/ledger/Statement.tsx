import { useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { paymentApi } from '../api/paymentApi';
import { pillClass } from '../components/Status';
import type { AccountStatementEntryResponse } from '../types/payment';

export function Statement({ selectedAccount }: { selectedAccount: string }) {
  const [statement, setStatement] = useState<AccountStatementEntryResponse[]>([]);
  const [error, setError] = useState('');
  const [version, reload] = useState(0);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    paymentApi.getAccountStatement(selectedAccount, 0, 20)
      .then(res => { if (active) setStatement(res.data.content); })
      .catch(err => { if (active) setError(err.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [selectedAccount, version]);

  return (
    <section className="panel">
      <div className="panel-header">
        <div>
          <h2 className="panel-title">Account statement</h2>
          <p className="panel-subtitle">
            {selectedAccount ? `Statement for ${selectedAccount}` : 'Select an account above'}
          </p>
        </div>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={loading}
          onClick={() => reload(version + 1)}
        >
          <RefreshCw size={13} />
          Reload
        </button>
      </div>

      {error ? <p role="alert">{error}</p> : loading ? <p>Loading statement…</p> : statement.length === 0 ? (
        <div className="empty-state">No ledger entries recorded for this account yet.</div>
      ) : (
        <div className="table-wrap">
          <table className="ledger-table">
            <thead>
              <tr>
                <th>Entry</th>
                <th>Type</th>
                <th className="num">Amount</th>
                <th className="num">Balance after</th>
                <th>Counterparty / payment</th>
              </tr>
            </thead>
            <tbody>
              {statement.map((row) => (
                <tr key={row.entryId}>
                  <td>
                    <span className={pillClass(row.entryType)}>{row.entryType}</span>
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>{row.transactionType}</td>
                  <td className="num">
                    {row.amount.toFixed(2)} {row.currency}
                  </td>
                  <td className="num">{row.balanceAfter.toFixed(2)}</td>
                  <td className="mono" style={{ fontSize: 11 }}>
                    {row.counterpartyAccountNumber ?? 'External'}
                    {row.paymentReference ? ` / ${row.paymentReference}` : ''}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
