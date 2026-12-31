import { useState } from 'react';
import { Activity, Landmark, Radio, Wallet } from 'lucide-react';
import { AccountsLedgerView } from './components/AccountsLedgerView';
import { KafkaAuditView } from './components/KafkaAuditView';
import { SimulatorView } from './components/SimulatorView';
import { WireInspector } from './components/WireInspector';
import { useAccounts } from './hooks/useAccounts';

const views = [
  { label: 'Simulator', icon: Activity },
  { label: 'Accounts & ledger', icon: Wallet },
  { label: 'Event audit', icon: Radio },
] as const;

const health = { checking: 'Connecting', up: 'Connected', down: 'Offline' };

export function App() {
  const [view, setView] = useState<string>('Simulator');
  const bank = useAccounts();

  return (
    <>
      <header className="topbar">
        <div className="bar-inner">
          <div className="brand"><span><Landmark size={21} /></span>ClearLedger</div>
          <nav aria-label="Workspace">
            {views.map(({ label, icon: Icon }) => (
              <button key={label} aria-current={view === label ? 'page' : undefined}
                onClick={() => setView(label)}>
                <Icon size={17} />{label}
              </button>
            ))}
          </nav>
          <div className={`health ${bank.backendStatus}`} role="status">
            <i />{health[bank.backendStatus]}
          </div>
          <WireInspector />
        </div>
      </header>
      <main>
        {bank.backendStatus === 'down' && (
          <div role="alert" className="banner banner-error">
            Cannot reach the API. Check the Spring Boot server on port 8080. We’ll retry automatically.
          </div>
        )}
        {bank.refreshError && bank.backendStatus === 'up' && (
          <div role="alert" className="banner banner-error">
            Could not refresh balances. Open Accounts &amp; ledger and try refreshing again.
          </div>
        )}
        <div hidden={view !== 'Simulator'}>
          <SimulatorView accounts={bank.accounts} onRefreshAccounts={bank.refreshAccounts}
            onEnsureDemoAccounts={bank.ensureDemoAccounts} />
        </div>
        {view === 'Accounts & ledger' && (
          <AccountsLedgerView accounts={bank.accounts} customerCodes={bank.customerCodes}
            onRefreshAccounts={bank.refreshAccounts} onCustomerCreated={bank.addCustomer}
            onAccountCreated={bank.addAccount} />
        )}
        {view === 'Event audit' && <KafkaAuditView />}
      </main>
    </>
  );
}
