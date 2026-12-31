import { useState } from 'react';
import { ApiError, paymentApi } from '../api/paymentApi';
import type { AccountResponse, AccountType } from '../types/payment';
import type { Report } from '../components/AccountsLedgerView';

interface Props {
  customerCodes: string[];
  onCustomerCreated: (code: string) => void;
  onAccountCreated: (account: AccountResponse) => void;
  setFeedback: Report;
}

export function AccountSetup({ customerCodes, onCustomerCreated, onAccountCreated, setFeedback }: Props) {
  const [busy, setBusy] = useState(false);
  // Customer form
  const [custCode, setCustCode] = useState(() => `CUST-${Math.floor(100 + Math.random() * 900)}`);
  const [custName, setCustName] = useState('Priya Nair');
  const [custEmail, setCustEmail] = useState(() => `priya.${Math.floor(100 + Math.random() * 900)}@fintech.dev`);

  // Account form
  const [acctCustomer, setAcctCustomer] = useState(customerCodes[0] ?? 'CUST-001');
  const [acctType, setAcctType] = useState<AccountType>('CUSTOMER_WALLET');
  const [acctCurrency, setAcctCurrency] = useState('USD');
  const [initialBalance, setInitialBalance] = useState('1500.00');

  async function handleCreateCustomer(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setFeedback(null);
    try {
      const res = await paymentApi.createCustomer({
        customerCode: custCode,
        fullName: custName,
        email: custEmail,
        kycStatus: 'VERIFIED',
      });
      onCustomerCreated(res.data.customerCode);
      setAcctCustomer(res.data.customerCode);
      setCustCode(`CUST-${Math.floor(100 + Math.random() * 900)}`);
      setCustEmail(`user.${Math.floor(100 + Math.random() * 900)}@fintech.dev`);
      setFeedback({ kind: 'success', text: `Registered customer ${res.data.customerCode}.` });
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof ApiError ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  }

  async function handleCreateAccount(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setFeedback(null);
    try {
      const res = await paymentApi.createAccount({
        customerCode: acctCustomer,
        accountType: acctType,
        currency: acctCurrency,
        initialBalance: Number(initialBalance),
      });
      onAccountCreated(res.data);
      setFeedback({
        kind: 'success',
        text: `Opened ${res.data.currency} account ${res.data.accountNumber} with opening balance ${res.data.balance.toFixed(2)}.`,
      });
    } catch (err) {
      setFeedback({ kind: 'error', text: err instanceof ApiError ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="two-col">
      <section className="panel">
        <h2 className="panel-title" style={{ marginBottom: 12 }}>Register customer</h2>
        <form onSubmit={handleCreateCustomer} className="form-grid">
          <div className="field">
            <label htmlFor="c-code">Customer code</label>
            <input id="c-code" className="input mono" value={custCode} onChange={(e) => setCustCode(e.target.value)} required />
          </div>
          <div className="field">
            <label htmlFor="c-name">Full name</label>
            <input id="c-name" className="input" value={custName} onChange={(e) => setCustName(e.target.value)} required />
          </div>
          <div className="field full">
            <label htmlFor="c-email">Email</label>
            <input id="c-email" type="email" className="input" value={custEmail} onChange={(e) => setCustEmail(e.target.value)} required />
          </div>
          <div className="field full">
            <button type="submit" className="btn btn-primary" disabled={busy}>
              Register customer
            </button>
          </div>
        </form>
      </section>

      <section className="panel">
        <h2 className="panel-title" style={{ marginBottom: 12 }}>Open account</h2>
        <form onSubmit={handleCreateAccount} className="form-grid">
          <div className="field">
            <label htmlFor="a-cust">Customer code</label>
            <input id="a-cust" className="input mono" value={acctCustomer} onChange={(e) => setAcctCustomer(e.target.value)} required />
          </div>
          <div className="field">
            <label htmlFor="a-type">Account type</label>
            <select id="a-type" className="select" value={acctType} onChange={(e) => setAcctType(e.target.value as AccountType)}>
              <option value="CUSTOMER_WALLET">Customer wallet</option>
              <option value="MERCHANT_SETTLEMENT">Merchant settlement</option>
              <option value="ESCROW">Escrow</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="a-curr">Currency</label>
            <select id="a-curr" className="select mono" value={acctCurrency} onChange={(e) => setAcctCurrency(e.target.value)}>
              <option value="USD">USD</option>
              <option value="INR">INR</option>
              <option value="EUR">EUR</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="a-bal">Opening balance</label>
            <input
              id="a-bal"
              type="number"
              step="0.01"
              min="0"
              className="input mono"
              value={initialBalance}
              onChange={(e) => setInitialBalance(e.target.value)}
              required
            />
          </div>
          <div className="field full">
            <button type="submit" className="btn btn-primary" disabled={busy}>
              Open account
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}
