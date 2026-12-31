import type { AccountResponse } from '../types/payment';
import { pillClass } from '../components/Status';

interface Props {
  accounts: AccountResponse[];
  selectedAccount: string;
  select: (account: AccountResponse) => void;
}

export function AccountsTable({ accounts, selectedAccount, select }: Props) {
  return (
    <section className="panel">
      <div className="panel-header">
        <div>
          <h2 className="panel-title">Accounts ({accounts.length})</h2>
          <p className="panel-subtitle">Select an account to see its latest entries.</p>
        </div>
      </div>

      {accounts.length === 0 ? (
        <div className="empty-state">Run a guided scenario or use Account setup to open your first account.</div>
      ) : (
        <div className="table-wrap">
          <table className="ledger-table">
            <thead>
              <tr>
                <th>Account number</th>
                <th>Customer</th>
                <th>Type</th>
                <th>Status</th>
                <th className="num">Balance</th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((acc) => (
                <tr
                  key={acc.accountNumber}
                  style={{
                    cursor: 'pointer',
                    background: selectedAccount === acc.accountNumber ? 'var(--accent-tint)' : undefined,
                  }}
                  onClick={() => select(acc)}
                >
                  <td><button className="link mono" aria-pressed={selectedAccount === acc.accountNumber}>
                    {acc.accountNumber}
                  </button></td>
                  <td>
                    {acc.customerName}{' '}
                    <span className="mono" style={{ color: 'var(--ink-muted)', fontSize: 12 }}>
                      ({acc.customerCode})
                    </span>
                  </td>
                  <td className="mono" style={{ fontSize: 12 }}>{acc.accountType.replaceAll('_', ' ').toLowerCase()}</td>
                  <td>
                    <span className={pillClass(acc.status)}>{acc.status}</span>
                  </td>
                  <td className="num">
                    {acc.balance.toFixed(2)} {acc.currency}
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
