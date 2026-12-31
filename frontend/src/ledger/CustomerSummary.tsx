import { useState } from 'react';
import { paymentApi } from '../api/paymentApi';
import type { CustomerFinancialSummaryResponse } from '../types/payment';

export function CustomerSummary({ code }: { code: string }) {
  const [summaryCode, setSummaryCode] = useState(code);
  const [customerSummary, setCustomerSummary] = useState<CustomerFinancialSummaryResponse | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  async function loadSummary() {
    setError('');
    setLoading(true);
    try {
      const result = await paymentApi.getCustomerSummary(summaryCode.trim());
      setCustomerSummary(result.data);
    } catch (err) {
      setCustomerSummary(null);
      setError(err instanceof Error ? err.message : String(err));
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="panel">
      <div className="panel-header">
        <div>
          <h2 className="panel-title">Customer summary</h2>
          <p className="panel-subtitle">View balances and settled payments by customer.</p>
        </div>
        <div className="input-row">
          <input
            className="input mono"
            style={{ width: 140 }}
            disabled={loading} value={summaryCode}
            onChange={(e) => { setSummaryCode(e.target.value); setCustomerSummary(null); }}
            placeholder="CUST-001"
            aria-label="Customer code for summary"
          />
          <button
            type="button"
            className="btn btn-primary btn-sm"
            disabled={loading || !summaryCode.trim()} onClick={loadSummary}
          >
            View summary
          </button>
        </div>
      </div>

      {!customerSummary ? (
        <div className="empty-state">{error || (loading ? 'Loading summary…' : 'Enter a customer code to view the summary.')}</div>
      ) : (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          <div className="kv-strip">
            <div className="kv-item">
              <span className="kv-label">Customer</span>
              <span className="kv-value">{customerSummary.fullName}</span>
            </div>
            <div className="kv-item">
              <span className="kv-label">Total payments</span>
              <span className="kv-value mono">{customerSummary.paymentSummary.totalPayments}</span>
            </div>
            <div className="kv-item">
              <span className="kv-label">Settled volume</span>
              <span className="kv-value mono">
                {customerSummary.paymentSummary.totalSettledAmount.toFixed(2)}
              </span>
            </div>
          </div>

          <div className="table-wrap">
            <table className="ledger-table">
              <thead>
                <tr>
                  <th>Currency</th>
                  <th className="num">Accounts</th>
                  <th className="num">Total balance</th>
                </tr>
              </thead>
              <tbody>
                {customerSummary.balancesByCurrency.map((b) => (
                  <tr key={b.currency}>
                    <td className="mono">{b.currency}</td>
                    <td className="num">{b.accountCount}</td>
                    <td className="num">{b.totalBalance.toFixed(2)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </section>
  );
}
