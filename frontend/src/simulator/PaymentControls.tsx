import { useState } from 'react';
import { CreditCard, RefreshCw } from 'lucide-react';
import { pillClass } from '../components/Status';
import type { AccountResponse, PaymentResponse } from '../types/payment';
import type { PaymentActions } from './usePayment';

type Props = { accounts: AccountResponse[]; actions: PaymentActions };

function Settlement({ accounts, actions, payment }: Props & { payment: PaymentResponse }) {
  const [source, setSource] = useState('');
  const [destination, setDestination] = useState('');
  const available = accounts.filter(a => a.currency === payment.currency && a.status === 'ACTIVE');
  const from = available.find(a => a.accountNumber === source)
    ?? available.find(a => a.customerCode === payment.customerId)
    ?? available[0];
  const recipients = available.filter(a => a !== from);
  const to = recipients.find(a => a.accountNumber === destination)
    ?? recipients.find(a => a.accountType === 'MERCHANT_SETTLEMENT')
    ?? recipients[0];

  function option(account: AccountResponse) {
    return <option key={account.accountNumber} value={account.accountNumber}>
      {account.customerName} · {account.balance.toFixed(2)} {account.currency} · {account.accountNumber}
    </option>;
  }

  if (!to) return (
    <div className="stack">
      <p>Settlement needs two active {payment.currency} accounts. Open them in Accounts &amp; ledger.</p>
      {payment.currency === 'USD' &&
        <button className="btn btn-secondary" disabled={actions.busy} onClick={actions.seed}>Prepare demo accounts</button>}
    </div>
  );
  return (
    <div className="stack">
      <label>From<select value={from.accountNumber} onChange={e => setSource(e.target.value)}>{available.map(option)}</select></label>
      <label>To<select value={to.accountNumber} onChange={e => setDestination(e.target.value)}>{recipients.map(option)}</select></label>
      <button className="btn btn-primary" disabled={actions.busy}
        onClick={() => actions.settle(from.accountNumber, to.accountNumber)}>Settle payment</button>
    </div>
  );
}

export function PaymentControls({ accounts, actions }: Props) {
  const [reason, setReason] = useState('Issuer bank gateway timeout');
  const { record, busy, refresh, transition } = actions;
  const payment = record?.details.payment;
  const status = payment?.status;
  return (
    <section className="panel">
      <div className="panel-header">
        <h2>Active payment</h2>
        {payment && <button className="btn btn-secondary btn-sm" disabled={busy} onClick={refresh}>
          <RefreshCw size={14} />Refresh
        </button>}
      </div>
      {!payment ? (
        <div className="empty-state"><CreditCard size={32} /><p>Create a payment to manage its status or settle funds.</p></div>
      ) : (
        <div className="stack">
          <div className="payment-summary">
            <strong>{payment.amount.toFixed(2)} {payment.currency}</strong>
            <span className={pillClass(payment.status)}>{payment.status}</span>
            <p>{payment.paymentReference} · Attempt {payment.attemptCount}</p>
          </div>
          {payment.failureReason && <p>{payment.failureReason}</p>}
          {(status === 'CREATED' || status === 'PROCESSING') && (
            <Settlement key={payment.paymentReference} accounts={accounts} actions={actions} payment={payment} />
          )}
          {status === 'FAILED' && (
            <button className="btn btn-primary" disabled={busy} onClick={() => transition('RETRY')}>Retry payment</button>
          )}
          {(status === 'CREATED' || status === 'PROCESSING') && (
            <fieldset className="stack" disabled={busy}>
              <legend>Change status without moving funds</legend>
              {status === 'CREATED' ? (
                <div className="action-bar">
                  <button className="btn btn-secondary" onClick={() => transition('PROCESSING')}>Start processing</button>
                  <button className="btn btn-secondary" onClick={() => transition('CANCELLED')}>Cancel payment</button>
                </div>
              ) : (
                <>
                  <label>Failure reason<input value={reason} onChange={e => setReason(e.target.value)} /></label>
                  <div className="action-bar">
                    <button className="btn btn-secondary" onClick={() => transition('SUCCESS')}>Mark succeeded</button>
                    <button className="btn btn-danger" disabled={!reason.trim()} onClick={() => transition('FAILED', reason)}>Fail payment</button>
                  </div>
                </>
              )}
            </fieldset>
          )}
        </div>
      )}
    </section>
  );
}
