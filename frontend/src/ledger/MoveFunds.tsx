import { useState } from 'react';
import type { Report } from '../components/AccountsLedgerView';
import { paymentApi } from '../api/paymentApi';
import type { AccountResponse } from '../types/payment';
import { describeError, randomKey } from '../simulator/model';

interface Props {
  accounts: AccountResponse[];
  selected?: AccountResponse;
  onRefresh: () => Promise<void>;
  setFeedback: Report;
}

type Action = 'deposit' | 'withdraw' | 'transfer';
const labels = { deposit: 'Deposit', withdraw: 'Withdraw', transfer: 'Transfer' };

export function MoveFunds({ accounts, selected, onRefresh, setFeedback }: Props) {
  const [action, setAction] = useState<Action>('deposit');
  const [source, setSource] = useState(selected?.accountNumber);
  const [busy, setBusy] = useState(false);
  const account = accounts.find(a => a.accountNumber === source) ?? selected;
  const targets = accounts.filter(a => a !== account && a.currency === account?.currency && a.status === 'ACTIVE');

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!account || busy) return;
    const form = new FormData(event.currentTarget);
    const data = { amount: Number(form.get('amount')), description: String(form.get('description')) };
    const key = randomKey(action);
    setBusy(true);
    setFeedback(null);
    try {
      const result = action === 'transfer'
        ? await paymentApi.transfer({
          ...data, sourceAccountNumber: account.accountNumber, destinationAccountNumber: String(form.get('target')),
        }, key)
        : await paymentApi[action]({ ...data, accountNumber: account.accountNumber }, key);
      const tx = result.data;
      setFeedback({ kind: 'success', text: `${labels[action]} complete · ${tx.amount.toFixed(2)} ${tx.currency} · ${tx.transactionReference}` });
      await onRefresh();
    } catch (error) {
      setFeedback({ kind: 'error', text: describeError(error) });
    } finally {
      setBusy(false);
    }
  }

  function option(a: AccountResponse) {
    return <option key={a.accountNumber} value={a.accountNumber}>
      {a.customerName} · {a.accountNumber} · {a.balance.toFixed(2)} {a.currency}
    </option>;
  }

  if (!account) return <p>Open an account under Account setup to move funds.</p>;
  return (
    <section className="panel">
      <h2>Move funds</h2>
      <form onSubmit={submit} className="form-grid">
        <label>Operation
          <select value={action} onChange={e => setAction(e.target.value as Action)}>
            {Object.entries(labels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
          </select>
        </label>
        <label>Amount ({account.currency})
          <input name="amount" required type="number" min="0.01" step="0.01" defaultValue="100.00" />
        </label>
        <label className="full">Account
          <select value={account.accountNumber} onChange={e => setSource(e.target.value)}>{accounts.map(option)}</select>
        </label>
        {action === 'transfer' && <label className="full">Destination account
          <select required name="target">{targets.map(option)}</select>
          {!targets.length && <small>Open a second {account.currency} account first.</small>}
        </label>}
        <label className="full">Description<input name="description" defaultValue="Manual clearing operation" /></label>
        <button className="btn btn-primary" disabled={busy || (action === 'transfer' && !targets.length)}>
          {labels[action]} funds
        </button>
      </form>
    </section>
  );
}
