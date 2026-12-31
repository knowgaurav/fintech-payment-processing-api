import { useState } from 'react';
import { Plus, RefreshCw } from 'lucide-react';
import type { AccountResponse, PaymentMethod } from '../types/payment';
import { randomKey, type NewPayment } from './model';

interface Props {
  accounts: AccountResponse[];
  busy: boolean;
  create: (payment: NewPayment, key: string) => void;
}

function newOrder() {
  return randomKey('ORD').slice(0, 12).toUpperCase();
}

export function PaymentForm({ accounts, busy, create }: Props) {
  const buyer = accounts.find(a => a.accountType === 'CUSTOMER_WALLET');
  const [customerId, setCustomer] = useState<string>();
  const [currency, setCurrency] = useState<string>();
  const [order, setOrder] = useState(newOrder);
  const [key, setKey] = useState(() => randomKey('idem'));

  function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    create({
      orderReference: order.trim(),
      customerId: String(values.get('customer')).trim(),
      amount: Number(values.get('amount')),
      currency: String(values.get('currency')),
      paymentMethod: values.get('method') as PaymentMethod,
    }, key);
  }

  return (
    <section className="panel">
      <h2>Create payment</h2>
      <form onSubmit={submit} className="form-grid">
        <label>Order reference
          <input required maxLength={100} value={order} onChange={e => setOrder(e.target.value)} />
        </label>
        <label>Customer code
          <input name="customer" required maxLength={100} value={customerId ?? buyer?.customerCode ?? 'CUST-SIM-01'}
            onChange={e => setCustomer(e.target.value)} />
        </label>
        <label>Amount
          <input name="amount" type="number" min="0.01" step="0.01" defaultValue="450.00" required />
        </label>
        <label>Currency
          <select name="currency" value={currency ?? buyer?.currency ?? 'USD'} onChange={e => setCurrency(e.target.value)}>
            <option>USD</option><option>INR</option><option>EUR</option>
          </select>
        </label>
        <label className="full">Payment method
          <select name="method">
            <option value="CARD">Card</option><option>UPI</option>
            <option value="BANK_TRANSFER">Bank transfer</option><option value="WALLET">Wallet</option>
          </select>
        </label>
        <div className="field full">
          <label htmlFor="idem-key">Idempotency key</label>
          <div className="input-row">
            <input id="idem-key" className="mono" value={key} placeholder="Optional"
              onChange={e => setKey(e.target.value)} />
            <button type="button" className="btn btn-secondary" title="Generate a new key and order reference"
              onClick={() => { setKey(randomKey('idem')); setOrder(newOrder()); }}>
              <RefreshCw size={16} /> New
            </button>
          </div>
          <small>Reuse this key to replay the request. Change the amount to test a conflict.</small>
        </div>
        <button className="btn btn-primary full" disabled={busy}><Plus size={17} />Create payment</button>
      </form>
    </section>
  );
}
