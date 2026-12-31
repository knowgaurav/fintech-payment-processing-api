import { useState } from 'react';
import { RefreshCw } from 'lucide-react';
import type { AccountResponse } from '../types/payment';
import { AccountSetup } from '../ledger/AccountSetup';
import { AccountsTable } from '../ledger/AccountsTable';
import { CustomerSummary } from '../ledger/CustomerSummary';
import { Statement } from '../ledger/Statement';
import { MoveFunds } from '../ledger/MoveFunds';
import { Notice } from './Status';

interface Props {
  accounts: AccountResponse[];
  customerCodes: string[];
  onRefreshAccounts: () => Promise<AccountResponse[]>;
  onCustomerCreated: (code: string) => void;
  onAccountCreated: (account: AccountResponse) => void;
}

type Feedback = { kind: 'success' | 'error'; text: string } | null;
export type Report = (value: Feedback) => void;
const sections = ['Balances', 'Move funds', 'Customer summary', 'Account setup'];

export function AccountsLedgerView(props: Props) {
  const [section, setSection] = useState(sections[0]);
  const [selected, setSelected] = useState('');
  const [feedback, setFeedback] = useState<Feedback>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [version, reload] = useState(0);
  const account = props.accounts.find(a => a.accountNumber === selected) ?? props.accounts[0];

  async function refresh() {
    setRefreshing(true);
    try {
      await props.onRefreshAccounts();
      reload(value => value + 1);
    } catch {
      // The shared balance warning remains visible until a refresh succeeds.
    } finally {
      setRefreshing(false);
    }
  }

  return (
    <>
      <div className="stage-header">
        <div><h1>Accounts &amp; ledger</h1><p>Check balances, move funds and review ledger entries.</p></div>
        <button className="btn btn-secondary" disabled={refreshing} onClick={refresh}>
          <RefreshCw size={16} />Refresh balances
        </button>
      </div>
      <div className="switcher" role="group" aria-label="Account tools">
        {sections.map(name => (
          <button key={name} aria-pressed={section === name}
            onClick={() => { setSection(name); setFeedback(null); }}>{name}</button>
        ))}
      </div>
      <Notice feedback={feedback} dismiss={() => setFeedback(null)} />
      {section === 'Balances' && (
        <>
          <AccountsTable accounts={props.accounts} selectedAccount={account?.accountNumber}
            select={a => setSelected(a.accountNumber)} />
          {account && <Statement key={account.accountNumber + version} selectedAccount={account.accountNumber} />}
        </>
      )}
      {section === 'Move funds' && <MoveFunds accounts={props.accounts} selected={account}
        onRefresh={refresh} setFeedback={setFeedback} />}
      {section === 'Customer summary' && <CustomerSummary code={account?.customerCode ?? props.customerCodes[0]} />}
      {section === 'Account setup' && <AccountSetup {...props} setFeedback={setFeedback}
        onAccountCreated={a => {
          props.onAccountCreated(a);
          setSelected(a.accountNumber);
          setSection('Balances');
        }} />}
    </>
  );
}
